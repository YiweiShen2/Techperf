// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.dim;

import dev.techperf.compat.ModReading;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Supplier;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.ThrownEnderpearl;
import net.minecraft.world.entity.vehicle.minecart.MinecartCommandBlock;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Portal;

/**
 * One thread per dimension, used only on ticks where the result is provably the same as ticking the dimensions one
 * after another. Opt-in: -Dtechperf.dimThreads=true.
 *
 * Vanilla ticks the dimensions in a fixed order D0, D1, D2 (overworld first). Here, once D0 has done the start of its
 * tick (world border, weather, sleeping, time and scheduled functions, which the others read), each later dimension Di
 * that passes the safety check starts on its own thread. It is the same as the serial order because:
 *
 * 1. Di never sees anything an earlier dimension does this tick. The moment Di is about to touch anything shared
 *    (create an entity, which takes the next global entity id; look up another dimension or anything in it; run a
 *    command or function; change a scoreboard or award an advancement; use a loot random sequence; post a task to the
 *    server thread; teleport something to another dimension) it stops and waits until D0..Di-1 have finished. From
 *    there on it runs exactly as it would have run after them.
 * 2. No earlier dimension touches Di this tick. Before Di starts, the earlier dimensions are checked for anything that
 *    could reach into it: an entity standing in a portal that leads there, a thrown ender pearl, a command block or a
 *    command block minecart. If any is found, Di runs after them as usual.
 * 3. Shared things that dimensions only read during a tick (game rules, registries, the player list) are safe. Shared
 *    things they write are either moved to the waiting step above or made per-thread (redstone wire's "is giving
 *    power" flag, dispenser success flags, mob sensor ranges), keeping the value vanilla would have at every read.
 *
 * Anything that still reaches a dimension running on another thread (block, chunk, block entity, entity or entity
 * list lookups, adding an entity, teleporting into it) is caught: it is logged as an error, the feature switches
 * itself off, and the access waits until that dimension has paused or finished, so the server does not hang.
 */
public final class DimThreads {
    /** The setting: changed by /techperf dimThreads on|off, read once at the start of every server tick. */
    /** Mod that makes dimension threads unavailable (its hooks are not applied), or null. */
    public static final String BLOCKED_BY = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("moonrise") ? "Moonrise" : null;
    public static volatile boolean on = BLOCKED_BY == null && dev.techperf.TechPerfConfig.dimThreads();
    /** {@link #on} as it was when this server tick's first level started, so a change never applies mid-tick. */
    private static boolean tickActive;
    public static final boolean STATS = Boolean.getBoolean("techperf.dimThreadsStats");
    private static volatile boolean disabled;
    private static boolean checkedEnvironment, envOk;

    /** True from the start point until the last level has finished. Read on hot paths: keep it cheap. */
    public static volatile boolean concurrentPhase;

    private static ServerLevel[] order = new ServerLevel[0];
    private static Lane[] lanes = new Lane[0];
    private static volatile int finishedUpTo = -1;            // levels 0..finishedUpTo have finished this tick
    private static Thread serverThread;
    private static volatile int serverIndex;                  // the level the server thread is ticking
    private static boolean logsOn;
    /**
     * Running a level on its own thread has a small cost (handing over, locks on a few shared tables), so it is only
     * done when there is something to overlap: the overworld and the other levels both take a noticeable time.
     * This only decides how the work is scheduled, never what the game does.
     */
    private static final long MIN_FIRST_NANOS = (long) (Double.parseDouble(System.getProperty("techperf.dimThreadsMinMs", "1.0")) * 1e6);
    private static final long MIN_GAIN_NANOS = (long) (Double.parseDouble(System.getProperty("techperf.dimThreadsMinGainMs", "0.25")) * 1e6);
    private static double[] ema = new double[0];
    private static long skippedSmall;
    /** UUIDs a lane found in no other level while some earlier level was still running, with the lowest such lane. */
    private static final ConcurrentHashMap<UUID, Integer> ASSUMED = new ConcurrentHashMap<>();
    private static final ThreadLocal<Lane> CURRENT = new ThreadLocal<>();

    /**
     * A thread of another mod that a level's tick hands its work to and waits for (LayerBot's bots). While the level
     * waits, only that thread runs, so it is part of the lane: same level, same waiting for earlier levels. Outside
     * such a turn it has no lane.
     */
    public interface LaneHelper {
        void techperf$setLane(Object lane);
        Object techperf$lane();
    }

    /** The lane the current thread works for, or null. */
    private static Lane current() {
        return Thread.currentThread() instanceof LaneHelper h ? (Lane) h.techperf$lane() : CURRENT.get();
    }

    /** Called by the thread ticking a level just before it hands over to the helper and waits for it. */
    public static void lend(Thread helper) {
        if (helper instanceof LaneHelper h) h.techperf$setLane(concurrentPhase ? CURRENT.get() : null);
    }

    /** The helper's turn is over. */
    public static void takeBack(Thread helper) {
        if (helper instanceof LaneHelper h && h.techperf$lane() != null) h.techperf$setLane(null);
    }

    private static long ticks, lanesStarted, lanesRefused, sharedWaits, laneNanos, overlapNanos;
    private static final ConcurrentHashMap<String, AtomicLong> WAIT_REASONS = new ConcurrentHashMap<>();
    private static final ConcurrentHashMap<String, AtomicLong> REFUSE_REASONS = new ConcurrentHashMap<>();
    public static final ConcurrentHashMap<String, AtomicLong> CALLERS = new ConcurrentHashMap<>();
    private static final StackWalker WALKER = StackWalker.getInstance();

    private static String caller() {
        return WALKER.walk(st -> st.map(f -> f.getClassName().replaceAll(".*\\.", "") + "." + f.getMethodName() + ":" + f.getLineNumber())
                .filter(f -> !f.startsWith("DimThreads.") && !f.contains("techperf$") && !f.contains("$mixinextras$"))
                .limit(7).collect(java.util.stream.Collectors.joining(" < ")));
    }

    public interface LevelHooks {
        void techperf$setOwnerThread(Thread t);
        int techperf$commandBlocks();
        /** Loaded command blocks whose command may reach outside this level (see {@link #isLocalCommand}). */
        int techperf$nonLocalCommandBlocks();
        /** Why this level writes server-wide state (weather, clocks) at the start of its tick, or null. */
        /** weatherLevels: how many levels after the first advance the shared weather this tick. */
        String techperf$writesServerState(int weatherLevels);
        boolean techperf$hasWeather();
        void techperf$trackCommandBlock(net.minecraft.world.level.block.entity.BlockEntity be, boolean add);
        java.util.List<net.minecraft.world.level.block.entity.BlockEntity> techperf$commandBlockList();
        /** Held by the owner while it changes the entity lookup and by other threads while they read it. */
        Object techperf$lookupLock();
        DimEntityLookup techperf$entityLookup();
    }

    public interface ServerHooks {
        void techperf$synchronizeTime(ServerLevel level);
    }

    /** How long a waiting thread spins before parking. Default 50 us on Apple Silicon (wake-up from park is slow on its
     *  efficiency cores), 0 elsewhere. -Dtechperf.dimSpinMicros=N overrides; 0 turns it off. Only changes how threads wait. */
    static final long SPIN_NANOS = spinNanos();
    private static long spinNanos() {
        String v = System.getProperty("techperf.dimSpinMicros");
        if (v != null) try { return Math.max(0, Long.parseLong(v.trim())) * 1000L; } catch (NumberFormatException ignored) {}
        String os = System.getProperty("os.name", ""), arch = System.getProperty("os.arch", "");
        return os.contains("Mac") && arch.equals("aarch64") ? 50_000L : 0L;
    }

    static final int IDLE = 0, RUNNING = 1, WAITING = 2, FINISHED = 3;

    static final class Lane extends Thread {
        final int index;
        volatile ServerLevel level;
        volatile BooleanSupplier hasTime;
        volatile boolean syncTime;
        volatile int state = IDLE;
        volatile int startGen;
        volatile Throwable error;
        volatile boolean serialized;                         // reached a shared operation this tick
        final List<ServerLevel> borrowed = new ArrayList<>(2);
        final Map<Object, Object[]> locals = new IdentityHashMap<>();
        long startNanos, serialNanos;
        volatile long endNanos;
        int idNext, idEnd;                                   // relaxed ids: this lane's reserved block
        long waitNanos;                                      // this tick: time spent waiting for earlier levels

        Lane(int index) {
            this.index = index;
            setName("techperf-dim-" + index);
            setDaemon(true);
        }

        @Override public void run() {
            int seen = 0;
            while (true) {
                if (SPIN_NANOS > 0 && startGen == seen) { long d = System.nanoTime() + SPIN_NANOS; while (startGen == seen && System.nanoTime() < d) Thread.onSpinWait(); }
                while (startGen == seen) LockSupport.park(this);
                seen = startGen;
                CURRENT.set(this);
                try {
                    if (syncTime) ((ServerHooks) level.getServer()).techperf$synchronizeTime(level);
                    level.tick(hasTime);
                } catch (Throwable t) {
                    error = t;
                } finally {
                    CURRENT.remove();
                    endNanos = System.nanoTime();
                    state = FINISHED;
                    LockSupport.unpark(serverThread);
                }
            }
        }
    }

    // =====================================================================================================
    // Server thread: called from tickChildren in place of level.tick(hasTime), for every level in order.
    // =====================================================================================================
    public static void tickLevel(MinecraftServer server, ServerLevel level, BooleanSupplier hasTime) {
        int idx = indexOf(server, level);
        if (idx == 0) tickActive = on;
        if (!tickActive) { long t0 = System.nanoTime(); level.tick(hasTime); dev.techperf.stats.LevelTimes.record(level, System.nanoTime() - t0); return; }
        serverIndex = idx;
        if (ema.length < order.length) ema = java.util.Arrays.copyOf(ema, order.length);
        if (idx == 0) {
            finishedUpTo = -1;
            long t0 = System.nanoTime();
            level.tick(hasTime);                       // starts the eligible lanes from startPoint()
            track(0, System.nanoTime() - t0);
            dev.techperf.stats.LevelTimes.record(level, System.nanoTime() - t0);
            levelFinished(0);
            return;
        }
        Lane lane = idx > 0 && idx < lanes.length ? lanes[idx] : null;
        if (lane != null && lane.level == level && lane.state != IDLE) {
            if (SPIN_NANOS > 0 && lane.state != FINISHED) { long d = System.nanoTime() + SPIN_NANOS; while (lane.state != FINISHED && System.nanoTime() < d) Thread.onSpinWait(); }
            while (lane.state != FINISHED) LockSupport.parkNanos(lane, 20_000);
            long end = lane.endNanos;
            track(idx, end - lane.startNanos);
            dev.techperf.stats.LevelTimes.record(level, Math.max(0, end - lane.startNanos - lane.waitNanos));
            lane.waitNanos = 0;
            laneNanos += end - lane.startNanos;
            overlapNanos += (lane.serialized ? lane.serialNanos : end) - lane.startNanos;
            publishLocals(lane);
            ((LevelHooks) level).techperf$setOwnerThread(serverThread);
            for (ServerLevel b : lane.borrowed) ((LevelHooks) b).techperf$setOwnerThread(serverThread);
            lane.borrowed.clear();
            lane.state = IDLE;
            Throwable t = lane.error;
            lane.error = null;
            levelFinished(idx);
            if (t != null) {
                if (t instanceof RuntimeException re) throw re;
                if (t instanceof Error er) throw er;
                throw new RuntimeException(t);
            }
            return;
        }
        long t0 = System.nanoTime();
        level.tick(hasTime);
        if (idx > 0) track(idx, System.nanoTime() - t0);
        dev.techperf.stats.LevelTimes.record(level, System.nanoTime() - t0);
        levelFinished(idx);
    }

    private static void track(int idx, long nanos) {
        if (idx >= 0 && idx < ema.length) ema[idx] += (nanos - ema[idx]) * 0.05;
    }

    private static boolean worthIt() {
        if (ema.length < order.length) return true;
        double others = 0;
        for (int i = 1; i < order.length; i++) others += ema[i];
        return ema[0] >= MIN_FIRST_NANOS && Math.min(ema[0], others) >= MIN_GAIN_NANOS;
    }

    /** Server thread: skip tickChildren's own time sync for a level whose lane already did it. */
    public static boolean laneSyncsTime(ServerLevel level) {
        if (!concurrentPhase) return false;
        for (Lane l : lanes) if (l != null && l.level == level && l.state != IDLE) return l.syncTime;
        return false;
    }

    private static void levelFinished(int idx) {
        finishedUpTo = idx;
        for (Lane l : lanes) if (l != null && l.state == WAITING) LockSupport.unpark(l);
        if (idx == order.length - 1) {
            concurrentPhase = false;
            runDeferredPortals();
            if (logsOn) {
                logsOn = false;
                for (ServerLevel l : order) ((LevelHooks) l).techperf$entityLookup().techperf$setLog(null);
                ASSUMED.clear();
            }
        }
    }

    private static int indexOf(MinecraftServer server, ServerLevel level) {
        for (int i = 0; i < order.length; i++) if (order[i] == level) return i == 0 && !sameLevels(server) ? rebuildIndex(server, level) : i;
        return rebuildIndex(server, level);
    }

    private static int rebuildIndex(MinecraftServer server, ServerLevel level) {
        rebuild(server);
        for (int i = 0; i < order.length; i++) if (order[i] == level) return i;
        return -1;
    }

    private static boolean sameLevels(MinecraftServer server) {
        int i = 0;
        for (ServerLevel l : server.getAllLevels()) { if (i >= order.length || order[i] != l) return false; i++; }
        return i == order.length;
    }

    private static void rebuild(MinecraftServer server) {
        List<ServerLevel> ls = new ArrayList<>();
        server.getAllLevels().forEach(ls::add);
        order = ls.toArray(new ServerLevel[0]);
        if (CROSS_SEEN.length < order.length) CROSS_SEEN = new long[order.length][order.length];
        serverThread = Thread.currentThread();
        if (lanes.length < order.length) {
            Lane[] n = new Lane[order.length];
            System.arraycopy(lanes, 0, n, 0, lanes.length);
            for (int i = Math.max(1, lanes.length); i < order.length; i++) { n[i] = new Lane(i); n[i].start(); }
            lanes = n;
        }
    }

    // =====================================================================================================
    // Start point: inside the first level's tick, after its time and weather update and scheduled functions.
    // =====================================================================================================
    private static boolean deferred;
    private static BooleanSupplier deferredHasTime;
    private static boolean afterCommands;

    public static void startPoint(ServerLevel first, BooleanSupplier hasTime) {
        deferred = false;
        if (!tickActive || disabled || order.length < 2 || order[0] != first || Thread.currentThread() != serverThread) return;
        // Command blocks run in the scheduled block ticks. When the first level has some whose command may reach other
        // levels, wait until those ticks are done, so every such command sees the other levels untouched. Later levels
        // with such command blocks only hold back the levels after them (refuseAll); their own commands pause at
        // shared("command") until the earlier levels are done. Command blocks that only summon, place blocks, clone
        // within the level or play particles/sounds there never touch another level, so they hold nothing back.
        if (DEFER_FOR_COMMANDS && ((LevelHooks) first).techperf$nonLocalCommandBlocks() > 0) {
            deferred = true; deferredHasTime = hasTime; return;
        }
        startLanes(first, hasTime, false);
    }

    /** First level's tick, after its scheduled block and fluid ticks (where command blocks run). */
    public static void afterScheduledTicks(ServerLevel level) {
        if (!deferred || order.length < 2 || order[0] != level || Thread.currentThread() != serverThread) return;
        deferred = false;
        startLanes(level, deferredHasTime, true);
    }

    static final boolean DEFER_FOR_COMMANDS = !Boolean.getBoolean("techperf.noCommandBlockDefer");

    /** Command blocks with level-local commands don't hold dimension threads back. Off: -Dtechperf.noLocalCmdBlocks=true. */
    public static final boolean LOCAL_CMDS = !Boolean.getBoolean("techperf.noLocalCmdBlocks");
    private static final java.util.Set<String> LOCAL_ROOTS = java.util.Set.of("summon", "setblock", "fill", "clone", "particle");
    private static final ConcurrentHashMap<String, Boolean> LOCAL_MEMO = new ConcurrentHashMap<>();

    /**
     * A command that can only touch the level it runs in: summon, setblock, fill, clone (not its from/to dimension
     * forms) or particle (no viewers; playsound always names targets), with no selector and no text component that is resolved against other entities
     * or scores. Anything else (execute, function, tp, data, scoreboard...) counts as reaching other levels.
     */
    public static boolean isLocalCommand(String cmd) {
        if (!LOCAL_CMDS || cmd == null) return false;
        Boolean b = LOCAL_MEMO.get(cmd);
        if (b == null) {
            b = classify(cmd);
            if (LOCAL_MEMO.size() < 4096) LOCAL_MEMO.put(cmd, b);
        }
        return b;
    }

    private static boolean classify(String cmd) {
        String c = cmd.strip();
        if (c.startsWith("/")) c = c.substring(1);
        if (c.isEmpty() || c.indexOf('@') >= 0) return false;
        String lower = c.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("selector") || lower.contains("score") || lower.contains("nbt") || lower.contains("interpret")) return false;
        String[] t = c.split("\\s+");
        if (!LOCAL_ROOTS.contains(t[0])) return false;
        if (t[0].equals("clone")) for (String x : t) if (x.equals("from") || x.equals("to")) return false;
        if (t[0].equals("particle")) {
            // Viewers after force/normal may name a player in another level.
            for (int i = 1; i < t.length; i++) if ((t[i].equals("force") || t[i].equals("normal")) && i != t.length - 1) return false;
        }
        return true;
    }

    /** Set while a command block runs a level-local command in the level its thread is ticking. */
    /** Held while a level counts the server-wide weather timers down. */
    public static final Object WEATHER = new Object();
    static final ThreadLocal<Boolean> LOCAL_RUN = new ThreadLocal<>();
    public static long localCmdRuns;
    /** BaseCommandBlock.performCommand: true if this run is level-local (the caller must call {@link #endLocalCommand}). */
    public static boolean beginLocalCommand(ServerLevel level, String cmd) {
        if (!concurrentPhase || !isLocalCommand(cmd)) return false;
        Lane lane = current();
        boolean own = lane != null ? lane.level == level : Thread.currentThread() == serverThread && order.length > 0 && order[0] == level;
        if (!own) return false;
        LOCAL_RUN.set(Boolean.TRUE);
        localCmdRuns++;
        return true;
    }
    public static void endLocalCommand() { LOCAL_RUN.remove(); }
    public static boolean inLocalCommand() { return LOCAL_RUN.get() != null; }

    private static void startLanes(ServerLevel first, BooleanSupplier hasTime, boolean commandsDone) {
        if (!tickActive || disabled) return;
        afterCommands = commandsDone;
        if (!environmentOk()) return;
        // The first ticks after start-up run in order: some mods do one-time setup in their first level tick.
        if (warmup < WARMUP_TICKS) { warmup++; refused("warmup", order.length - 1); return; }
        String mod = ModGuards.refuse(first);
        if (mod != null) { refused(mod, order.length - 1); return; }
        String carpet = CarpetState.unsafe(java.util.Arrays.asList(order));
        if (carpet != null) { refused("carpet:" + carpet, order.length - 1); return; }
        if (!worthIt()) { skippedSmall++; return; }
        ticks++;
        boolean sync = first.getServer().getTickCount() % 20 == 0;
        // Decide for every level before starting any: refuse() reads the earlier levels' entities, which must not
        // be ticking on a lane while they are read.
        String[] whys = new String[order.length];
        refuseAll(whys);
        if (Verify.ON && ticks % 100 == 1) {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < order.length; i++) sb.append(order[i].dimension().identifier()).append(" cmd=").append(((LevelHooks) order[i]).techperf$commandBlocks())
                    .append(" nonLocal=").append(((LevelHooks) order[i]).techperf$nonLocalCommandBlocks()).append(" why=").append(whys[i]).append("; ");
            Verify.LOG.info("[techperf dim] {}", sb);
        }
        for (int i = 1; i < order.length; i++) {
            String why = whys[i];
            if (why != null) { refused(why, 1); continue; }
            if (!logsOn) {
                logsOn = true;
                for (ServerLevel l : order) ((LevelHooks) l).techperf$entityLookup().techperf$setLog(ConcurrentHashMap.newKeySet());
            }
            ModTurn.active = true;
        concurrentPhase = true;
            Lane lane = lanes[i];
            lane.level = order[i];
            lane.hasTime = hasTime;
            lane.syncTime = false;   // 26.4: no per-level time sync in tickChildren
            lane.serialized = false;
            lane.error = null;
            ((LevelHooks) order[i]).techperf$setOwnerThread(lane);
            lane.state = RUNNING;
            lane.startNanos = System.nanoTime();
            lane.startGen++;
            LockSupport.unpark(lane);
            lanesStarted++;
        }
    }

    private static void refused(String why, int n) {
        lanesRefused += n;
        REFUSE_REASONS.computeIfAbsent(why, k -> new AtomicLong()).addAndGet(n);
    }

    /** Why level i may not run concurrently this tick, or null. Server thread, before anything ticks entities. */
    /** Reason -> (what and where -> how often), for /techperf report. Server thread only. */
    public static final java.util.Map<String, java.util.Map<String, Integer>> EXAMPLES = new java.util.LinkedHashMap<>();

    private static String example(String why, Entity e) {
        var m = EXAMPLES.computeIfAbsent(why, k -> new java.util.HashMap<>());
        String k = net.minecraft.world.entity.EntityType.getKey(e.getType()) + " in " + e.level().dimension().identifier()
                + " near " + (e.getBlockX() >> 3 << 3) + " " + (e.getBlockY() >> 3 << 3) + " " + (e.getBlockZ() >> 3 << 3);
        if (m.size() < 200 || m.containsKey(k)) m.merge(k, 1, Integer::sum);
        return why;
    }

    public static java.util.Map<String, Long> refuseCounts() {
        java.util.Map<String, Long> m = new java.util.TreeMap<>();
        REFUSE_REASONS.forEach((k, v) -> m.put(k, v.get()));
        return m;
    }

    public static String carpetNow() {
        java.util.List<ServerLevel> ls = java.util.Arrays.asList(order);
        if (ls.isEmpty()) return "(no levels yet)"; Object u = CarpetState.unsafe(ls); return u == null ? "none" : String.valueOf(u);
    }

    public static String unknownModsText() { return checkedEnvironment ? unknownMods : "(not checked yet)"; }

    /**
     * Why each later level may not run concurrently this tick (whys[i], null = it may). Every earlier level's entities
     * are walked once for all later levels; for each level the reasons are found in the same order as checking it alone.
     */
    private static void refuseAll(String[] whys) {
        int n = order.length;
        // A level that writes server-wide weather or clock state at the start of its tick must run after every earlier
        // level, and every later level must run after it, so it and all later levels tick in order.
        int weather = 0;
        for (int a = 1; a < n; a++) if (((LevelHooks) order[a]).techperf$hasWeather()) weather++;
        for (int a = 1; a < n; a++) {
            String w = ((LevelHooks) order[a]).techperf$writesServerState(weather);
            if (w != null) { for (int i = a; i < n; i++) if (whys[i] == null) whys[i] = w; break; }
        }
        for (int a = 0; a < n - 1; a++) {
            ServerLevel earlier = order[a];
            boolean open = false;
            for (int i = a + 1; i < n; i++) {
                if (whys[i] != null) continue;
                if (!(a == 0 && afterCommands) && ((LevelHooks) earlier).techperf$nonLocalCommandBlocks() > 0) whys[i] = "commandBlock";
                else if (!fast && functionsMayRun(earlier)) whys[i] = "dataPackFunctions";
                else if (!fast && CROSS_SEEN[a][i] != 0 && earlier.getServer().getTickCount() - CROSS_SEEN[a][i] < 200) whys[i] = "recentCrossDimensionLookup";
                else open = true;
            }
            if (!open) continue;
            PORTAL_CHUNKS.clear();
            for (Entity e : earlier.getAllEntities()) {
                boolean pending = false;
                for (int i = a + 1; i < n; i++) {
                    if (whys[i] != null) continue;
                    String w = entityWhy(e, earlier, order[i]);
                    if (w != null) whys[i] = w; else pending = true;
                }
                if (!pending) break;
            }
        }
    }

    private static Object functionsFor;
    private static boolean rewardFunctions, enchantFunctions;

    /**
     * Data packs (and mods that contain one) can run a function, which may touch every dimension, from an advancement's
     * reward or an enchantment while a dimension ticks. Fast mode instead waits when it happens, see {@link #serverThreadHazard}.
     */
    private static boolean functionsMayRun(ServerLevel level) {
        var server = level.getServer();
        var all = server.getAdvancements();
        if (functionsFor != all) {   // /reload makes a new one
            functionsFor = all;
            rewardFunctions = enchantFunctions = false;
            for (var a : all.getAllAdvancements()) if (a.value().rewards().function().isPresent()) { rewardFunctions = true; break; }
            for (var e : server.registryAccess().lookupOrThrow(net.minecraft.core.registries.Registries.ENCHANTMENT))
                if (String.valueOf(e.effects()).contains("RunFunction")) { enchantFunctions = true; break; }
        }
        return enchantFunctions || rewardFunctions && !level.players().isEmpty();
    }

    private static String entityWhy(Entity e, ServerLevel earlier, ServerLevel target) {
        if (e instanceof ThrownEnderpearl p && pearlMayMoveOwnerAcross(p, earlier)) return example("enderPearl", e);
        if (e instanceof MinecartCommandBlock) return example("commandMinecart", e);
        if (!fast && ownerIn(e, target)) return example("ownerInOtherDimension", e);
        if (!fast && REF_CHECK && referenceIn(e, target)) return example("referenceInOtherDimension", e);
        // An entity goes through a portal in its own tick only if it was inside one at its last move
        // (insidePortalThisTick). One that just arrived from the other side still carries the old,
        // spent PortalProcessor for a tick; it cannot travel back now.
        // In fast mode such a trip is made after every dimension has finished (deferPortal), so nothing has to pause.
        if (fast && portalTripCanWait(e)) return null;
        if (e.portalProcess != null && (e.portalProcess.isInsidePortalThisTick() || movesBeforePortalCheck(e))
                && portalMayLeadTo(e, earlier, target)) return example("portal", e);
        if (mayEnterPortalThisTick(e, earlier, target, PORTAL_CHUNKS)) return example("portalSameTick", e);
        return null;
    }

    /**
     * Falling blocks, arrows, shulker bullets and end crystals call handlePortal right after they move, so they can
     * step into a portal and go through it within one tick, which the portalProcess check above cannot see coming.
     * Such an entity is treated as a possible traveller if any portal block that leads to the target is within reach
     * of its bounding box this tick (its speed plus a block of slack). Unloaded chunks in reach count as possible.
     */
    /** Per level checked in refuse(): chunk -> 1 no portal block, 2 has one, 3 not loaded. */
    private static final it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap PORTAL_CHUNKS = new it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap();

    private static byte portalState(ServerLevel from, int cx, int cz, it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap cache) {
        long k = net.minecraft.world.level.ChunkPos.pack(cx, cz);
        byte v = cache.get(k);
        if (v != 0) return v;
        net.minecraft.world.level.chunk.LevelChunk c = from.getChunkSource().getChunkNow(cx, cz);
        if (c == null) v = 3;
        else {
            v = 1;
            for (var sec : c.getSections()) if (!sec.hasOnlyAir() && sec.maybeHas(st -> st.getBlock() instanceof Portal)) { v = 2; break; }
        }
        cache.put(k, v);
        return v;
    }

    /**
     * A pearl moves its owner to where it lands. That only crosses dimensions when the owner is in another one; a pearl
     * whose owner is offline (a stasis chamber) or in the pearl's own dimension cannot touch another dimension this
     * tick. Only commands and other dimensions' players move players between dimensions, and neither happens while
     * this level ticks entities. Portals are checked separately.
     */
    /**
     * Pets, horses and projectiles look up their owner by UUID, in every dimension. If the owner is in a dimension
     * that would be ticking at the same time, vanilla would have read it before that dimension's tick.
     */
    private static boolean ownerIn(Entity e, ServerLevel target) {
        java.util.UUID u = null;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o) { var r = o.getOwnerReference(); if (r != null) u = r.getUUID(); }
        else if (e instanceof net.minecraft.world.entity.projectile.Projectile) {
            var r = ((dev.techperf.mixin.dimt.DimProjectileOwnerAccessor) e).techperf$owner(); if (r != null) u = r.getUUID();
        }
        if (u == null) return false;
        Entity o = target.getEntity(u);
        if (o == null) return false;
        return !(relaxedOwners && o instanceof net.minecraft.server.level.ServerPlayer);
    }

    /**
     * Any other remembered entity (EntityReference field: last hurt by mob or player, anger target, item thrower,
     * TNT or effect-cloud owner, ...) that is in the target level right now. Resolving such a reference looks the UUID
     * up in every dimension, or returns the remembered object itself, which may be ticking in that level. Off:
     * -Dtechperf.noRefCheck=true.
     */
    static final boolean REF_CHECK = !Boolean.getBoolean("techperf.noRefCheck");
    private static final ClassValue<java.lang.invoke.VarHandle[]> REF_FIELDS = new ClassValue<>() {
        @Override protected java.lang.invoke.VarHandle[] computeValue(Class<?> c) {
            List<java.lang.invoke.VarHandle> out = new ArrayList<>();
            for (Class<?> k = c; k != null && k != Object.class; k = k.getSuperclass()) {
                for (java.lang.reflect.Field f : k.getDeclaredFields()) {
                    if (java.lang.reflect.Modifier.isStatic(f.getModifiers()) || f.getType() != net.minecraft.world.entity.EntityReference.class) continue;
                    try {
                        f.setAccessible(true);
                        out.add(java.lang.invoke.MethodHandles.privateLookupIn(k, java.lang.invoke.MethodHandles.lookup()).unreflectVarHandle(f));
                    } catch (Throwable t) { return null; }   // unreadable: treat every entity of this class as referencing
                }
            }
            return out.toArray(new java.lang.invoke.VarHandle[0]);
        }
    };

    private static boolean referenceIn(Entity e, ServerLevel target) {
        java.lang.invoke.VarHandle[] fs = REF_FIELDS.get(e.getClass());
        if (fs == null) return true;
        for (java.lang.invoke.VarHandle h : fs) {
            Object r = h.get(e);
            if (r == null) continue;
            Entity o = target.getEntity(((net.minecraft.world.entity.EntityReference<?>) r).getUUID());
            if (o != null && !(relaxedOwners && o instanceof net.minecraft.server.level.ServerPlayer)) return true;
        }
        return false;
    }

    /** [from][to] server tick when a level looked up an entity in a later level outside split ticks. */
    private static long[][] CROSS_SEEN = new long[3][3];

    /** Called for every cross-dimension entity lookup outside split ticks, to learn lookups the checks above miss. */
    public static void noteCrossLookup(Level from, Entity found) {
        ServerLevel[] o = order;
        int a = -1, b = -1;
        for (int k = 0; k < o.length; k++) { if (o[k] == from) a = k; if (o[k] == found.level()) b = k; }
        if (a < 0 || b <= a) return;
        if (relaxedOwners && found instanceof net.minecraft.server.level.ServerPlayer) return;
        if (CROSS_SEEN.length < o.length) CROSS_SEEN = new long[o.length][o.length];
        CROSS_SEEN[a][b] = Math.max(1, o[0].getServer().getTickCount());
    }

    private static boolean pearlMayMoveOwnerAcross(ThrownEnderpearl p, ServerLevel level) {
        var ref = ((dev.techperf.mixin.dimt.DimProjectileOwnerAccessor) p).techperf$owner();
        if (ref == null) return false;
        java.util.UUID u = ref.getUUID();
        Entity owner = null;
        for (ServerLevel l : level.getServer().getAllLevels()) { owner = l.getEntity(u); if (owner != null) break; }
        if (owner == null) owner = level.getServer().getPlayerList().getPlayer(u);
        return owner != null && owner.level() != level;
    }

    /**
     * Fast mode: whether this entity's trip through a portal can be made at the end of the tick instead of holding back
     * the other dimension. Not for players and what they ride, nor for flying projectiles, falling blocks and end
     * crystals, whose tick goes on differently once they have crossed. An arrow stuck in a block does not move at all.
     */
    private static boolean portalTripCanWait(Entity e) {
        if (!portalsDeferrable() || e instanceof net.minecraft.world.entity.player.Player) return false;
        if (movesBeforePortalCheck(e) && !(e instanceof dev.techperf.mixin.dimt.DimArrowAccessor a && a.techperf$isInGround())) return false;
        if (e.isVehicle()) for (Entity p : e.getIndirectPassengers()) if (p instanceof net.minecraft.world.entity.player.Player) return false;
        return true;
    }

    /** -1 not looked at yet, 0 DimEntityMixin's portal hook is missing (another mod changed handlePortal), 1 present. */
    private static int portalHook = -1;
    private static final boolean DEFER_FIRST_LEVEL = !Boolean.getBoolean("techperf.noPortalDefer");
    private static boolean portalsDeferrable() {
        if (portalHook < 0) portalHook = DEFER_FIRST_LEVEL && ModGuards.hasHandler("net.minecraft.world.entity.Entity", "techperf$deferPortal") ? 1 : 0;
        return portalHook == 1;
    }

    /** Entities whose tick moves them (and marks portals they touch) before their own portal check. */
    private static boolean movesBeforePortalCheck(Entity e) {
        return e instanceof net.minecraft.world.entity.item.FallingBlockEntity || e instanceof net.minecraft.world.entity.projectile.arrow.AbstractArrow
                || e instanceof net.minecraft.world.entity.projectile.ShulkerBullet || e instanceof net.minecraft.world.entity.boss.enderdragon.EndCrystal
                || e instanceof net.minecraft.world.entity.projectile.ThrowableProjectile
                || e instanceof net.minecraft.world.entity.projectile.hurtingprojectile.AbstractHurtingProjectile;
    }

    private static boolean mayEnterPortalThisTick(Entity e, ServerLevel from, ServerLevel to, it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap chunks) {
        if (!movesBeforePortalCheck(e)) return false;
        net.minecraft.world.phys.Vec3 v = e.getDeltaMovement();
        double r = Math.abs(v.x) + Math.abs(v.y) + Math.abs(v.z) + 1.0;
        net.minecraft.world.phys.AABB bb = e.getBoundingBox();
        if (bb.minY - r > from.getMaxY() + 1 || bb.maxY + r < from.getMinY()) return false;   // above or below the world
        int cx0 = net.minecraft.util.Mth.floor(bb.minX - r) >> 4, cx1 = net.minecraft.util.Mth.floor(bb.maxX + r) >> 4;
        int cz0 = net.minecraft.util.Mth.floor(bb.minZ - r) >> 4, cz1 = net.minecraft.util.Mth.floor(bb.maxZ + r) >> 4;
        boolean any = false;
        for (int cx = cx0; cx <= cx1 && !any; cx++) for (int cz = cz0; cz <= cz1; cz++) {
            byte st = portalState(from, cx, cz, chunks);
            if (st == 3) return true;
            if (st == 2) { any = true; break; }
        }
        if (!any) return false;
        net.minecraft.world.phys.AABB b = bb.inflate(r);
        int x0 = net.minecraft.util.Mth.floor(b.minX), y0 = net.minecraft.util.Mth.floor(b.minY), z0 = net.minecraft.util.Mth.floor(b.minZ);
        int x1 = net.minecraft.util.Mth.floor(b.maxX), y1 = net.minecraft.util.Mth.floor(b.maxY), z1 = net.minecraft.util.Mth.floor(b.maxZ);
        y0 = Math.max(y0, from.getMinY()); y1 = Math.min(y1, from.getMaxY());
        if (y0 > y1) return false;
        var cache = from.getChunkSource();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            net.minecraft.world.level.chunk.LevelChunk c = cache.getChunkNow(cx, cz);
            if (c == null) return true;
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                int si = c.getSectionIndexFromSectionY(sy);
                if (si < 0 || si >= c.getSections().length) continue;
                var sec = c.getSections()[si];
                if (sec.hasOnlyAir() || !sec.maybeHas(st -> st.getBlock() instanceof Portal)) continue;
                for (int x = Math.max(x0, cx << 4); x <= Math.min(x1, (cx << 4) + 15); x++)
                    for (int y = Math.max(y0, sy << 4); y <= Math.min(y1, (sy << 4) + 15); y++)
                        for (int z = Math.max(z0, cz << 4); z <= Math.min(z1, (cz << 4) + 15); z++) {
                            var blk = sec.getBlockState(x & 15, y & 15, z & 15).getBlock();
                            if (blk instanceof Portal p && portalBlockMayLeadTo(p, from, to)) return true;
                        }
            }
        }
        return false;
    }

    private static boolean portalBlockMayLeadTo(Portal p, ServerLevel from, ServerLevel to) {
        MinecraftServer s = from.getServer();
        if (p == Blocks.END_GATEWAY) return false;
        if (p == Blocks.NETHER_PORTAL) return to == (from.dimension() == Level.NETHER ? s.getLevel(Level.OVERWORLD) : s.getLevel(Level.NETHER));
        if (p == Blocks.END_PORTAL) return to == (from.dimension() == Level.END ? s.getLevel(Level.OVERWORLD) : s.getLevel(Level.END));
        return true;
    }

    private static boolean portalMayLeadTo(Entity e, ServerLevel from, ServerLevel to) {
        var pp = e.portalProcess;
        MinecraftServer s = from.getServer();
        if (pp.isSamePortal((Portal) Blocks.END_GATEWAY)) return false;                       // stays in the end
        if (pp.isSamePortal((Portal) Blocks.NETHER_PORTAL))
            return to == (from.dimension() == Level.NETHER ? s.getLevel(Level.OVERWORLD) : s.getLevel(Level.NETHER));
        if (pp.isSamePortal((Portal) Blocks.END_PORTAL))
            return to == (from.dimension() == Level.END ? s.getLevel(Level.OVERWORLD) : s.getLevel(Level.END));
        return true;                                                                         // unknown portal: could go anywhere
    }

    // =====================================================================================================
    // Shared operations: a concurrent level waits here until every earlier level has finished.
    // =====================================================================================================
    /**
     * Relaxed ids (opt-in, /techperf relaxedIds on): a dimension on its own thread takes entity ids from a block
     * reserved from the global counter instead of waiting for the earlier dimensions. Ids stay unique; only their
     * numbers differ from vanilla, which shifts which tick some mob AI does its full goal update (tickCount + id).
     */
    public static volatile boolean relaxedIds = dev.techperf.TechPerfConfig.relaxedIds();
    public static long relaxedIdsUsed;
    /**
     * Relaxed owners (opt-in): a pet, horse or projectile may look up its owner player in a dimension that is ticking
     * at the same time. Which player it finds is the same as vanilla (players only change dimension or leave between
     * level ticks); what it then reads from them (health, who last hurt them) may be from part-way through that
     * dimension's tick instead of before it.
     */
    public static volatile boolean relaxedOwners = dev.techperf.TechPerfConfig.relaxedOwners();
    public static long relaxedOwnerLookups;
    /**
     * Fast mode (opt-in, /techperf dimThreads fast): relaxed ids and owners, no pausing for cross-dimension lookups of
     * any kind, and safety errors are logged instead of turning threads off. Portal travel, pearls, command blocks
     * and Carpet's global features still pause, because running them concurrently could crash or duplicate.
     */
    public static volatile boolean fast = dev.techperf.TechPerfConfig.fast();
    static { if (fast) { relaxedIds = true; relaxedOwners = true; } }

    public static int nextEntityId(java.util.concurrent.atomic.AtomicInteger counter) {
        if (relaxedIds && concurrentPhase) {
            Lane lane = current();
            if (lane != null) {
                if (lane.idNext >= lane.idEnd) { int start = counter.getAndAdd(1024); lane.idNext = start + 1; lane.idEnd = start + 1025; }
                relaxedIdsUsed++;
                return lane.idNext++;
            }
        }
        return counter.incrementAndGet();
    }

    public static void shared(String what) {
        if (!concurrentPhase) return;
        if (Verify.ON && LOCAL_RUN.get() != null) Verify.check("dim.localCmd", what.equals("entityId") || what.equals("adminBroadcast"), what + " <- " + caller());
        Lane lane = current();
        if (lane == null || lane.serialized) return;
        if (finishedUpTo < lane.index - 1) {
            sharedWaits++;
            WAIT_REASONS.computeIfAbsent(what, k -> new AtomicLong()).incrementAndGet();
            {
                if (CALLERS.size() < 64) CALLERS.computeIfAbsent(what + " <- " + caller(), k -> new AtomicLong()).incrementAndGet();
            }
            lane.state = WAITING;
            long w0 = System.nanoTime();
            if (SPIN_NANOS > 0) { long d = System.nanoTime() + SPIN_NANOS; while (finishedUpTo < lane.index - 1 && System.nanoTime() < d) Thread.onSpinWait(); }
            // levelFinished wakes the lane's own thread; a helper thread looks again by itself.
            if (Thread.currentThread() == lane) while (finishedUpTo < lane.index - 1) {
                LockSupport.parkNanos(lane, 1_000_000_000L);
                if (System.nanoTime() - w0 > 2_000_000_000L && finishedUpTo < lane.index - 1 && blockingEarlier(lane)) {
                    // Can't happen with the checks at start-up. Going on now can differ from vanilla; waiting would hang the server.
                    disabled = true;
                    Verify.LOG.error("[techperf] dimension threading: {} waits for its turn ({}) while holding a lock an earlier dimension needs. It goes on; dimension threading is now off until restart. Please report this.", lane.getName(), what, new Exception("stack trace"));
                    break;
                }
            }
            else while (finishedUpTo < lane.index - 1) LockSupport.parkNanos(lane, 50_000);
            lane.waitNanos += System.nanoTime() - w0;
            lane.state = RUNNING;
        } else WAIT_REASONS.computeIfAbsent(what + "(no wait)", k -> new AtomicLong()).incrementAndGet();
        lane.serialized = true;
        lane.serialNanos = System.nanoTime();
        ((LevelHooks) lane.level).techperf$setOwnerThread(lane);   // in case something borrowed it while we waited
        publishLocals(lane);
    }

    private static boolean blockingEarlier(Lane lane) {
        java.lang.management.ThreadMXBean mx = java.lang.management.ManagementFactory.getThreadMXBean();
        List<Thread> earlier = new ArrayList<>(List.of(serverThread));
        for (Lane l : lanes) if (l != null && l.index < lane.index) earlier.add(l);
        for (Thread t : earlier) {
            java.lang.management.ThreadInfo i = mx.getThreadInfo(t.threadId());
            if (i != null && i.getLockOwnerId() == lane.threadId()) return true;
        }
        return false;
    }

    /**
     * Another mod is about to use something of its own that all dimensions share ({@link ModTurn}): wait for the earlier
     * ones. Not while a class is being set up, which Java itself does only once and under a lock.
     */
    static void modTurn(String mod) {
        if (!concurrentPhase) return;
        Lane lane = current();
        if (lane == null || lane.serialized) return;
        if (finishedUpTo < lane.index - 1 && WALKER.walk(st -> st.anyMatch(f -> f.getMethodName().equals("<clinit>")))) return;
        shared("mod " + mod);
    }

    /** True on a thread that is ticking a level concurrently and has not yet reached a shared operation. */
    public static boolean inConcurrentLane() {
        if (!concurrentPhase) return false;
        Lane lane = current();
        return lane != null && !lane.serialized;
    }

    // ---- values that vanilla keeps in one global field, kept per lane until the lane is serialized ----
    public static final Object MISSING = new Object();

    /**
     * In a concurrent lane: the value this lane last wrote to the global with this key, or, if it has not written it
     * this tick, MISSING after waiting until the earlier levels are done (so the caller reads the global, exactly as
     * vanilla would). Outside concurrent lanes: MISSING.
     */
    public static Object localGet(Object key) {
        if (!inConcurrentLane()) return MISSING;
        Object[] v = current().locals.get(key);
        if (v != null) return v[0];
        shared("globalRead");
        return MISSING;
    }

    /** In a concurrent lane, records the write and returns true; the caller must then not write the global. */
    public static boolean localSet(Object key, Object value, Consumer<?> publish) {
        if (!inConcurrentLane()) return false;
        Object[] v = current().locals.computeIfAbsent(key, k -> new Object[2]);
        v[0] = value;
        v[1] = publish;
        return true;
    }

    @SuppressWarnings("unchecked")
    private static void publishLocals(Lane lane) {
        if (lane.locals.isEmpty()) return;
        for (Object[] v : lane.locals.values()) ((Consumer<Object>) v[1]).accept(v[0]);
        lane.locals.clear();
    }

    // =====================================================================================================
    // Access to a level from a thread that does not own it right now.
    // =====================================================================================================
    private static Lane runningLaneOf(ServerLevel target) {
        for (Lane l : lanes) if (l != null && l.level == target && l.state != IDLE) return l;
        return null;
    }

    /** Called when the current thread is not the owner of target and is about to use it. */
    public static void foreignAccess(ServerLevel target, String what) {
        if (!concurrentPhase) return;
        Lane me = current();
        Lane owner = runningLaneOf(target);
        if (owner == null) {
            // target is ticked by the server thread in the usual order. A lane may use it after the earlier levels are
            // done (the server thread is then only waiting for lanes and does not touch it).
            if (me == null) return;
            shared(what);
            ((LevelHooks) target).techperf$setOwnerThread(me);
            if (!me.borrowed.contains(target)) me.borrowed.add(target);
            return;
        }
        if (owner == me) return;
        // Another mod's own thread: it runs beside the game in vanilla too. Waiting here could hang a level that waits for it.
        if (me == null && Thread.currentThread() != serverThread) return;
        // A lane that has finished but not been collected yet still owns its level: it has already ticked, so this
        // access comes too late for the vanilla order. Report it, then take the level so the access cannot hang.
        violation(target, what);
        while (owner.state == RUNNING) LockSupport.parkNanos(20_000);
        ((LevelHooks) target).techperf$setOwnerThread(Thread.currentThread());
        if (me != null && !me.borrowed.contains(target)) me.borrowed.add(target);
    }

    /**
     * Entity lookup by UUID in a level owned by another thread. If the level is running concurrently and this UUID did
     * not come or go there this tick, the answer is the same as at the start of the tick, which is what vanilla sees.
     */
    public static Entity lookupFromOtherThread(ServerLevel target, UUID uuid, Supplier<Entity> original) {
        Lane me = current();
        Lane owner = runningLaneOf(target);
        if (owner == null || owner == me) {
            if (owner == null && me != null) foreignAccess(target, "entityLookup");
            return original.get();
        }
        var log = ((LevelHooks) target).techperf$entityLookup().techperf$log();
        Entity e;
        synchronized (((LevelHooks) target).techperf$lookupLock()) { e = original.get(); }
        if (e == null && log != null && !log.contains(uuid)) return null;
        foreignAccess(target, "entityLookup");
        return original.get();
    }

    /**
     * ServerLevel.getEntityInAnyDimension from a lane that has not reached a shared operation, after the lane's own
     * level had no such entity. Vanilla would look in the other levels in order, with the earlier ones finished and the
     * later ones not yet started. A level that does not have the UUID now, and has not added or removed it this tick,
     * gives the same "not here" answer, so the lane need not wait. For an earlier level that is still running, the lane
     * records that it relied on the UUID staying absent there; if that level then adds it (it would have to load that
     * very entity from disk or receive it through a portal this tick), this is reported as a violation.
     * Any other case waits for the earlier levels and then does the vanilla lookup.
     */
    public static Entity anyDimension(ServerLevel self, UUID uuid, Supplier<Entity> original) {
        Lane me = current();
        for (ServerLevel l : order) {
            if (l == self) continue;
            DimEntityLookup lk = ((LevelHooks) l).techperf$entityLookup();
            var log = lk.techperf$log();
            Entity e;
            synchronized (lk) { e = log == null ? null : (Entity) ((net.minecraft.world.level.entity.EntityLookup<?>) lk).getEntity(uuid); }
            if (log == null || e != null || log.contains(uuid)) { shared("entityLookup"); return original.get(); }
        }
        // Earlier levels may still add this UUID somewhere before they finish; if one does, that is reported.
        if (finishedUpTo < me.index - 1) ASSUMED.merge(uuid, me.index, Math::min);
        if (STATS) WAIT_REASONS.computeIfAbsent("entityLookup(wait-free)", k -> new AtomicLong()).incrementAndGet();
        return null;
    }

    /** An entity with this UUID is being added to some level's lookup while levels overlap. */
    public static void entityAdded(UUID uuid) {
        Integer by = ASSUMED.get(uuid);
        if (by == null) return;
        Lane me = current();
        int adder = me != null ? me.index : serverIndex;
        if (adder < by) assumptionBroken(uuid);
    }

    private static void assumptionBroken(UUID uuid) {
        if (disabled) return;
        disabled = true;
        Verify.LOG.error("[techperf] dimension threading: entity {} appeared in a level after another level had looked it up and "
                + "found nothing. This tick may differ from vanilla. Dimension threading is now off until restart; please report this.", uuid, new Exception("stack trace"));
    }

    /** An entity is about to move from one level to another. */
    public static void teleport(Level from, Level to) {
        if (!concurrentPhase || from == to || !(to instanceof ServerLevel t)) return;
        shared("teleport");
        foreignAccess(t, "teleport");
    }

    public static long arcadeSkips, arcadeAsync, relaxedScores, packetSends, deferredPortals, poiInline, laneRandoms;
    public static final ThreadLocal<Boolean> IN_POI = new ThreadLocal<>();
    private static final ThreadLocal<net.minecraft.util.RandomSource> LANE_RANDOM = ThreadLocal.withInitial(net.minecraft.util.RandomSource::create);

    /** Fast mode: loot random sequences are shared by all dimensions; a dimension on its own thread uses its own. */
    public static net.minecraft.util.RandomSource laneRandomSequence() {
        if (!fast || !inConcurrentLane()) return null;
        laneRandoms++;
        return LANE_RANDOM.get();
    }
    private static final java.util.concurrent.ConcurrentLinkedQueue<Runnable> PORTALS = new java.util.concurrent.ConcurrentLinkedQueue<>();

    /**
     * Fast mode: a mob or item going through a portal is teleported after every dimension has finished this tick,
     * instead of making its dimension wait for the others to find its destination, or (coming from the first
     * dimension) keeping the destination from running alongside. From an earlier to a later dimension it therefore
     * gets its first tick on the other side one tick later than in vanilla. Falling blocks always go at once: what
     * they do in the rest of that tick is what sand duplicators rely on.
     */
    public static boolean deferPortal(Entity e, ServerLevel from, Runnable r) {
        if (!fast || !concurrentPhase || e instanceof net.minecraft.world.entity.item.FallingBlockEntity) return false;
        if (!inConcurrentLane() && !leadsToRunningLane(e, from)) return false;
        PORTALS.add(r);
        deferredPortals++;
        return true;
    }

    /** On the server thread: whether the portal e is going through may lead to a level that is ticking on a lane now. */
    private static boolean leadsToRunningLane(Entity e, ServerLevel from) {
        if (current() != null || Thread.currentThread() != serverThread || e.portalProcess == null) return false;
        for (Lane l : lanes) if (l != null && l.state != IDLE && l.level != from && portalMayLeadTo(e, from, l.level)) return true;
        return false;
    }

    private static void runDeferredPortals() {
        Runnable r;
        while ((r = PORTALS.poll()) != null) {
            try { r.run(); } catch (Throwable t) { Verify.LOG.error("[techperf] deferred portal teleport failed", t); }
        }
    }
    public static final ThreadLocal<Boolean> RELAXED_SCORE = new ThreadLocal<>();

    /** True when the current lane is ticking this level right now. */
    public static boolean laneOwns(net.minecraft.world.level.Level level) {
        Lane l = current();
        return l != null && l.level == level;
    }

    public static boolean calledFromArcadeBlockChanged() {
        return WALKER.walk(st -> st.limit(6).anyMatch(f -> { String m = f.getMethodName(); return m.endsWith("$onBlockChanged") && m.contains("arcade"); }));
    }

    public static boolean calledFromReplayPacket() {
        return WALKER.walk(st -> st.limit(6).anyMatch(f -> f.getMethodName().endsWith("$arcade-replay$onPacket")));
    }

    public static long selfLookups;

    /** True on a lane looking up its own dimension by key (villagers checking their own POIs do this). */
    public static boolean laneLooksUpItself(net.minecraft.resources.ResourceKey<Level> key) {
        if (!concurrentPhase) return false;
        Lane lane = current();
        if (lane == null || lane.level == null || lane.level.dimension() != key) return false;
        selfLookups++;
        return true;
    }

    /** The lane's own thread only: a helper thread (see {@link LaneHelper}) is not "the server thread" in vanilla either. */
    public static boolean isLaneThread() { return concurrentPhase && CURRENT.get() != null; }

    /**
     * Fast mode: before something that may reach any dimension runs, lets the dimensions that tick alongside finish or
     * come to a stop at their own waiting point (they stay there until this one is done), so nothing is touched by two
     * threads at once. False if that takes over a second.
     */
    private static boolean othersStopped(Lane self, String what) {
        long t0 = 0;
        for (Lane l : lanes) {
            if (l == null || l == self) continue;
            while (l.state == RUNNING) {
                if (t0 == 0) { t0 = System.nanoTime(); WAIT_REASONS.computeIfAbsent(what + "(others first)", k -> new AtomicLong()).incrementAndGet(); }
                else if (System.nanoTime() - t0 > 1_000_000_000L) return false;
                LockSupport.parkNanos(20_000);
            }
        }
        return true;
    }

    public static void serverThreadHazard(String what) {
        if (!concurrentPhase) return;
        Lane self = current();
        if (fast && (self != null ? self.serialized : Thread.currentThread() == serverThread) && othersStopped(self, what)) return;
        if (self != null) return;
        if (Verify.ON && LOCAL_RUN.get() != null) Verify.check("dim.localCmd", false, what + " <- " + caller());
        for (Lane l : lanes) if (l != null && (l.state == RUNNING || l.state == WAITING)) { violation(l.level, what); return; }
    }

    /** -Dtechperf.dimThreadsKeepOnError: log safety errors but keep dimension threads on (not guaranteed vanilla). */
    public static final boolean KEEP_ON_ERROR = Boolean.getBoolean("techperf.dimThreadsKeepOnError");
    public static final java.util.Map<String, Integer> KEPT_ERRORS = new java.util.concurrent.ConcurrentHashMap<>();

    /** Called by /techperf dimThreads on|exact|fast: clears a safety switch-off so threads run again from the next tick. Returns whether it was off. */
    public static boolean reEnable() {
        boolean was = disabled;
        if (was) Verify.LOG.info("[techperf] dimension threading turned back on by command after an earlier safety error.");
        disabled = false;
        return was;
    }

    private static void violation(ServerLevel target, String what) {
        if (disabled) return;
        if (KEEP_ON_ERROR || fast) {
            String k = what + " -> " + target.dimension().identifier();
            if (KEPT_ERRORS.merge(k, 1, Integer::sum) == 1)
                Verify.LOG.warn("[techperf] dimension threading: {} on {} reached {} while it was ticking on its own thread. "
                        + "Kept on because -Dtechperf.dimThreadsKeepOnError is set; this tick may differ from vanilla. Further ones are only counted (see /techperf report).",
                        what, Thread.currentThread().getName(), target.dimension().identifier(), new Exception("stack trace"));
            return;
        }
        disabled = true;
        Verify.LOG.error("[techperf] dimension threading: {} on {} reached {} while it was ticking on its own thread. "
                + "This tick may differ from vanilla. Dimension threading is now off until restart; please report this with the stack trace.",
                what, Thread.currentThread().getName(), target.dimension().identifier(), new Exception("stack trace"));
    }

    // =====================================================================================================
    // Environment: only mods known to be safe, and no Carpet features that record into global tables.
    // =====================================================================================================
    private static String unknownMods = "", onlyFast = "";

    private static final int WARMUP_TICKS = 100;
    private static int warmup;

    /** One sentence for /techperf mspt on what the dimensions are really doing. */
    public static String msptLine() {
        if (!on) return "Dimension threads are off: the server tick is about the sum of these.";
        if (disabled) return "Dimension threads turned themselves off after a safety error (see the server log): the server tick is about the sum of these.";
        if (checkedEnvironment && envOk && !fast && !onlyFast.isEmpty()) return "Dimension threads are switched on, but these mods need fast mode for them: " + onlyFast + ". The dimensions run one after another, so the server tick is about the sum of these.";
        if (checkedEnvironment && !envOk) return "Dimension threads are switched on but blocked by these mods: " + unknownMods + ". The dimensions run one after another, so the server tick is about the sum of these.";
        return "Dimension threads are on: when they overlap, the server tick is about the slowest dimension. Run /techperf dimThreads to see how often they overlap.";
    }

    /** Lines for /techperf dimThreads. */
    public static List<String> statusLines() {
        List<String> l = new ArrayList<>();
        l.add("Dimension threads: " + (on ? (fast ? "on, fast mode (not exactly vanilla)" : "on") : "off") + (dev.techperf.TechPerfConfig.dimThreadsForcedByFlag() ? " (startup flag -Dtechperf.dimThreads is set)" : ""));
        if (disabled) l.add("Turned itself off after a safety error; see the server log. Run /techperf dimThreads on to try again.");
        if (checkedEnvironment && !envOk) l.add("Can't run with these mods installed: " + unknownMods);
        if (checkedEnvironment && envOk && !fast && !onlyFast.isEmpty()) l.add("Only in fast mode with these mods, because they may reach other dimensions while they tick: " + onlyFast);
        if (ModReading.needsRestart()) l.add("Dimension threads were switched on after the start. Restart the server once so TechPerf can prepare these mods.");
        else if (checkedEnvironment && !envOk) l.add("The server log says why. If you know a mod is safe, start with -Dtechperf.dimThreadsAllow=<mod id>,<mod id>.");
        if (on && !disabled && (!checkedEnvironment || envOk)) {
            l.add("Ticks split across cores: " + ticks + ", not worth splitting: " + skippedSmall + ", paused for Carpet/TIS features or other reasons: " + lanesRefused);
            StringBuilder b = new StringBuilder();
            REFUSE_REASONS.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue().get(), a.getValue().get())).limit(5)
                    .forEach(e -> b.append(b.length() == 0 ? "" : ", ").append(e.getKey()).append(" ").append(e.getValue().get()));
            if (b.length() > 0) l.add("Paused because of: " + b);
            l.add(overlapLine());
            if (relaxedScores > 0) l.add("Player stat scores updated without waiting (fast mode): " + relaxedScores);
            if (packetSends > 0) l.add("Packets sent without waiting: " + packetSends);
            if (selfLookups > 0) l.add("Dimension looked up itself without waiting: " + selfLookups);
            if (poiInline > 0) l.add("Village/POI updates done without waiting: " + poiInline);
            if (laneRandoms > 0) l.add("Loot rolls with the dimension's own random (fast mode): " + laneRandoms);
            if (deferredPortals > 0) l.add("Portal trips done at the end of the tick instead of waiting (fast mode): " + deferredPortals);
            if (arcadeAsync > 0) l.add("Server Replay packet and entity events handled without waiting: " + arcadeAsync);
            if (arcadeSkips > 0) l.add("Server Replay block events handled without waiting: " + arcadeSkips);
            l.add("Relaxed owners: " + (relaxedOwners ? "on (" + relaxedOwnerLookups + " owner lookups without waiting)" : "off (/techperf relaxedOwners on to stop pets and projectiles whose owner is in another dimension from pausing)"));
            l.add("Relaxed entity ids: " + (relaxedIds ? "on (" + relaxedIdsUsed + " entities created without waiting)" : "off (/techperf relaxedIds on to stop the nether and end waiting to create entities)"));
            l.add("Stopped running alongside because of: " + waitReasons());
        }
        return l;
    }

    private static boolean environmentOk() {
        if (!checkedEnvironment) {
            ModReading.start();
            if (!ModReading.done()) return false;          // in a moment
            checkedEnvironment = true;
            List<String> unknown = new ArrayList<>(ModReading.verdict());
            List<String> guardProblems = new ArrayList<>();
            if (!ModGuards.init(guardProblems)) unknown.addAll(guardProblems);
            envOk = unknown.isEmpty();
            unknownMods = String.join(", ", unknown);
            onlyFast = String.join(", ", ModReading.onlyFast());
            if (!envOk) Verify.LOG.warn("[techperf] dimension threading stays off: not known to be safe with it: {}", unknown);
            else if (!fast && !onlyFast.isEmpty()) Verify.LOG.warn("[techperf] dimension threading stays off: these mods may reach other dimensions while they tick, which is only allowed in fast mode (/techperf dimThreads fast): {}", onlyFast);
            else Verify.LOG.info("[techperf] dimension threading is on ({} mode)", fast ? "fast" : "exact");
        }
        return envOk && (fast || onlyFast.isEmpty());
    }

    /** How much of the nether/end tick time really ran at the same time as the overworld. */
    public static String overlapLine() {
        double lane = laneNanos / 1e6, ov = overlapNanos / 1e6;
        return String.format("Nether/end time on their own threads: %.0f ms, of which %.0f ms (%.0f%%) ran alongside the overworld; the rest waited for it.",
                lane, ov, lane > 0 ? 100 * ov / lane : 0);
    }

    public static String waitReasons() {
        StringBuilder b = new StringBuilder();
        WAIT_REASONS.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue().get(), a.getValue().get())).limit(12)
                .forEach(e -> b.append(b.length() == 0 ? "" : ", ").append(e.getKey()).append(" ").append(e.getValue().get()));
        return b.length() == 0 ? "none" : b.toString();
    }

    public static String stats() {
        return String.format("notWorthIt=%d ", skippedSmall) + String.format("ticks=%d lanesStarted=%d refused=%d %s sharedWaits=%d %s laneMs=%.1f overlapMs=%.1f%s",
                ticks, lanesStarted, lanesRefused, REFUSE_REASONS, sharedWaits, WAIT_REASONS,
                laneNanos / 1e6, overlapNanos / 1e6, disabled ? " DISABLED" : "") + (STATS ? "\n  callers " + CALLERS : "");
    }
}
