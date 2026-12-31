// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.dim;

import dev.techperf.util.Verify;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiFunction;
import java.util.function.Function;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Other mods that keep server-wide state which levels touch while they tick. Each is made safe for dimension threads
 * here, or the levels run one after another for the ticks where it matters, as they do without TechPerf.
 *
 * Collective: per-level spawn queues in two WeakHashMaps that every level reads at the start of its tick. A get on a
 * WeakHashMap can modify it, so they are swapped for synchronized ones. It also keeps one server-wide stack of "who is
 * dropping loot right now"; mobs can die in two levels at once, so each thread gets its own stack. Its optional
 * features (placed-block tracking, spawn replacing, head and block entity caches) share plain maps, whose users wait for
 * their turn (ModReading.collective); without those waits levels tick in order while a mod uses one of them.
 * GCA: a server-wide list of planned actions that every level runs and edits at the end of its tick (auto-fish), and
 * plain maps for replacing fake players' tools and respawning them.
 * SMP PvP bot, and pvptraining, its later versions (2.0.0 and 2.2.0 reviewed): the bots think at the start of the server
 * tick, before any level. During the levels only its damage hook runs: it reads the bot list, which nothing changes then,
 * and counts a hit only for the bot fight the hurt entity belongs to. No guard needed.
 * LayerBot (0.6.1 and 0.6.5 reviewed) and BuilderBot, its name since 0.7.0 (0.7.0 reviewed): each bot runs its script on a thread of its own, and its player's tick waits for that thread.
 * LayerBotScriptMixin makes that thread part of the lane for the length of the turn, so it uses the level freely and
 * waits for earlier levels where the lane would. What a bot does to all levels (chat to every op, saving the bot list)
 * waits too (LayerBotBotsMixin). Its long searches run beside the game, but only read blocks, through LayerBot's own
 * chunk lookup; our caches are for the level's own thread and are skipped. Levels tick in order when a bot has been
 * disconnected, because it leaves the player list in the middle of its level's tick, and, if a version of LayerBot does
 * not fit these mixins, while a bot is in any later level: its thread would wait for the lane that is waiting for it.
 * Server Replay: recorders take packets from every level.
 * Vanish: a cache map filled during ticks (see VanishManagerMixin, which locks it).
 */
public final class ModGuards {
    private ModGuards() {}

    private static MethodHandle replayPlayers, replayChunks, replayClosing;
    private static Field gcaAutoFish;
    private static List<?> gcaPlan;
    private static Field gcaReplaceTool, gcaRespawn;
    private static MethodHandle collectiveTracksBlocks;
    private static Field collectiveHeads;
    private static Collection<?> collectiveSpawnRules, collectiveCachedTypes;
    private static boolean replayLocked;
    private static Class<?> layerBot;
    private static boolean layerBotLanes, puzzlesLib;

    /** Server thread, once. False if a mod we need to guard has a shape we don't recognise. */
    static boolean init(List<String> problems) {
        FabricLoader fl = FabricLoader.getInstance();
        boolean ok = true;
        puzzlesLib = fl.isModLoaded("puzzleslib") && !dev.techperf.compat.ModReading.takesTurns("puzzleslib");
        if (fl.isModLoaded("appleskin") && !hasHandler("squeek.appleskin.network.SyncHandler", "techperf$sharedMaps")) { problems.add("appleskin (its player maps have changed)"); ok = false; }
        if (fl.isModLoaded("balm") && !hasHandler("net.blay09.mods.balm.fabric.internal.FabricBalm$1", "techperf$isRunning")) { problems.add("balm (its lookups have changed)"); ok = false; }
        if (fl.isModLoaded("collective")) {
            try {
                // The package was renamed from natamus to serilum in the 26.4 versions.
                String root = null;
                for (String r : new String[] {"com.serilum.", "com.natamus."})
                    if (exists(r + "collective_common_fabric.events.CollectiveEvents")) { root = r; break; }
                if (root == null) throw new ClassNotFoundException("CollectiveEvents");
                Class<?> c = Class.forName(root + "collective_common_fabric.events.CollectiveEvents");
                swapWeakMap(c, "entitiesToSpawn");
                swapWeakMap(c, "entitiesToRide");
                String fabricEvents = root + "collective.fabric.events.CollectiveFabricEvents";
                if (exists(fabricEvents)) {
                    Class<?> e = Class.forName(fabricEvents);
                    if (hasField(e, "livingEntitiesDroppingLoot")) {
                        Field f = e.getField("livingEntitiesDroppingLoot");
                        if (!Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers()) || f.getType() != ArrayDeque.class)
                            throw new IllegalStateException("livingEntitiesDroppingLoot has changed");
                        if (!(f.get(null) instanceof PerThreadDeque)) f.set(null, new PerThreadDeque<>());
                        swapWeakMap(e, "capturedDeathDrops");
                    }
                }
                if (!dev.techperf.compat.ModReading.takesTurns("collective")) {
                String placed = root + "collective_common_fabric.features.PlayerPlacedBlocksFeature";
                if (exists(placed))
                    collectiveTracksBlocks = MethodHandles.publicLookup().findStatic(Class.forName(placed), "isTrackingBlocks", MethodType.methodType(boolean.class));
                String flags = root + "collective_common_fabric.data.FeatureFlags";
                if (exists(flags)) {
                    collectiveHeads = Class.forName(flags).getField("shouldCachePlayerHeads");
                    collectiveSpawnRules = (Collection<?>) Class.forName(root + "collective_common_fabric.data.GlobalVariables").getField("globalSAMs").get(null);
                    collectiveCachedTypes = (Collection<?>) Class.forName(root + "collective_common_fabric.data.GlobalCaches").getField("serverSideBlockEntityTypes").get(null);
                }
                }
            } catch (Throwable t) { ok = false; problems.add("collective (" + t + ")"); }
        }
        if (fl.isModLoaded("gca")) {
            try {
                Class<?> ext = Class.forName("dev.dubhe.gugle.carpet.GcaExtension");
                gcaPlan = (List<?>) ext.getField("PLAN_FUNCTION").get(null);
                gcaAutoFish = Class.forName("dev.dubhe.gugle.carpet.GcaSetting").getField("fakePlayerAutoFish");
                if (gcaAutoFish.getType() != boolean.class) throw new IllegalStateException("fakePlayerAutoFish has changed");
                Class<?> gs = Class.forName("dev.dubhe.gugle.carpet.GcaSetting");
                if (hasField(gs, "fakePlayerAutoReplaceTool")) gcaReplaceTool = gs.getField("fakePlayerAutoReplaceTool");
                if (hasField(gs, "fakePlayerAutoRespawn")) gcaRespawn = gs.getField("fakePlayerAutoRespawn");
            } catch (Throwable t) { ok = false; problems.add("gca (" + t + ")"); }
        }
        if (fl.isModLoaded("server-replay")) {
            // A build of Server Replay that ReplayRecorderMixin does not fit: keep levels in order while it records.
            replayLocked = hasHandler("net.casual.arcade.replay.recorder.ReplayRecorder", "techperf$recordLocked")
                    && hasHandler("net.casual.arcade.replay.util.ReplayOptimizerUtils", "techperf$laneIsServerThread");
            if (!replayLocked) try {
                MethodHandles.Lookup lk = MethodHandles.publicLookup();
                MethodType mt = MethodType.methodType(Collection.class);
                replayPlayers = lk.findStatic(Class.forName("net.casual.arcade.replay.recorder.player.ReplayPlayerRecorders"), "recorders", mt);
                Class<?> chunks = Class.forName("net.casual.arcade.replay.recorder.chunk.ReplayChunkRecorders");
                replayChunks = lk.findStatic(chunks, "recorders", mt);
                replayClosing = lk.findStatic(chunks, "closing", mt);
            } catch (Throwable t) { ok = false; problems.add("server-replay (" + t + ")"); }
        }
        String bots = fl.isModLoaded("builderbot") ? "builderbot" : "layerbot";
        if (fl.isModLoaded(bots)) {
            String in = "dev." + bots + ".";
            try {
                layerBot = Class.forName(in + "server.FakePlayer");
                layerBotLanes = DimThreads.LaneHelper.class.isAssignableFrom(Class.forName(in + "core.Script$BotThread"))
                        && hasHandler(in + "core.Script", "techperf$lend") && hasHandler(in + "core.Script", "techperf$takeBack")
                        && hasHandler(in + "server.Bots", "techperf$allLevels");
                if (!layerBotLanes) Verify.LOG.info("[techperf] dimension threading: this version of {} is not known; levels run in order while a bot is outside the overworld", bots);
            }
            catch (Throwable t) { ok = false; problems.add(bots + " (" + t + ")"); }
        }
        if (fl.isModLoaded("vanish")) {
            boolean locked = hasHandler("me.drex.vanish.util.VanishManager", "techperf$lockCache");
            if (!locked) { ok = false; problems.add("vanish (its player cache could not be locked)"); }
        }
        return ok;
    }

    /** Whether one of our mixins made it into another mod's class. */
    static boolean hasHandler(String cls, String name) {
        try {
            for (java.lang.reflect.Method m : Class.forName(cls).getDeclaredMethods()) if (m.getName().contains(name)) return true;
        } catch (Throwable ignored) {}
        return false;
    }

    /** Server Replay is installed, and either its recorders are locked or {@link #refuse} keeps levels in order while it records. */
    public static boolean replayGuarded() { return replayLocked || replayPlayers != null && replayClosing != null; }

    /** Server thread, before lanes start: why levels must run one after another this tick, or null. */
    static String refuse(ServerLevel first) {
        try {
            if (layerBot != null) for (ServerPlayer p : first.getServer().getPlayerList().getPlayers()) {
                if (!layerBot.isInstance(p)) continue;
                if (!layerBotLanes && p.level() != first) return "layerbot:botOutsideFirstDimension";
                if (!p.connection.isAcceptingMessages()) return "layerbot:botLeaving";
            }
            // Puzzles Lib notes on the block being broken by a player that its experience is to be collected. In a tick that
            // happens for a player who let go of the block just before it broke, and for fake players.
            if (puzzlesLib) for (ServerPlayer p : first.getServer().getPlayerList().getPlayers())
                if (p.getClass() != ServerPlayer.class || ((dev.techperf.mixin.dimt.DimGameModeAccessor) p.gameMode).techperf$hasDelayedDestroy()) return "puzzleslib:playerDigging";
            if (gcaAutoFish != null && (gcaAutoFish.getBoolean(null) || !gcaPlan.isEmpty())) return "gca:plannedActions";
            if (isOn(gcaReplaceTool) || isOn(gcaRespawn)) return "gca:fakePlayerTools";
            if (collectiveTracksBlocks != null && (boolean) collectiveTracksBlocks.invokeExact()) return "collective:placedBlocks";
            if (collectiveHeads != null && (collectiveHeads.getBoolean(null) || !collectiveSpawnRules.isEmpty() || !collectiveCachedTypes.isEmpty()))
                return "collective:sharedCaches";
            if (replayPlayers != null && (!((Collection<?>) replayPlayers.invoke()).isEmpty()
                    || !((Collection<?>) replayChunks.invoke()).isEmpty() || !((Collection<?>) replayClosing.invoke()).isEmpty()))
                return "serverReplay:recording";
        } catch (Throwable t) {
            Verify.LOG.warn("[techperf] dimension threading: could not check another mod's state; levels run in order", t);
            return "modCheckFailed";
        }
        return null;
    }

    /** GCA's String rules: "false" is off. */
    private static boolean isOn(Field rule) throws IllegalAccessException {
        return rule != null && !"false".equals(String.valueOf(rule.get(null)));
    }

    private static boolean exists(String name) {
        return ModGuards.class.getClassLoader().getResource(name.replace('.', '/') + ".class") != null;
    }

    private static boolean hasField(Class<?> c, String name) {
        for (Field f : c.getFields()) if (f.getName().equals(name)) return true;
        return false;
    }

    /** Replaces a public static WeakHashMap with a synchronized copy. */
    private static void swapWeakMap(Class<?> c, String name) throws ReflectiveOperationException {
        Field f = c.getField(name);
        if (!Modifier.isStatic(f.getModifiers()) || Modifier.isFinal(f.getModifiers()) || f.getType() != WeakHashMap.class)
            throw new IllegalStateException(name + " has changed");
        @SuppressWarnings("unchecked") WeakHashMap<Object, Object> old = (WeakHashMap<Object, Object>) f.get(null);
        if (old instanceof SyncWeakHashMap) return;
        SyncWeakHashMap<Object, Object> n = new SyncWeakHashMap<>();
        if (old != null) synchronized (old) { n.putAll(old); }
        f.set(null, n);
    }

    /** VanishManagerMixin locks Vanish's cache with this. */
    public static final class VanishGuard {
        public static final Object LOCK = new Object();
    }

    /** Collective's loot stack: push, peek and remove are all it uses, always within one entity's death on one thread. */
    static final class PerThreadDeque<E> extends ArrayDeque<E> {
        private final transient ThreadLocal<ArrayDeque<E>> own = ThreadLocal.withInitial(ArrayDeque::new);
        @Override public void push(E e) { this.own.get().push(e); }
        @Override public E peek() { return this.own.get().peek(); }
        @Override public boolean remove(Object o) { return this.own.get().remove(o); }
        @Override public E pop() { return this.own.get().pop(); }
        @Override public boolean isEmpty() { return this.own.get().isEmpty(); }
        @Override public int size() { return this.own.get().size(); }
    }

    /** A WeakHashMap whose every operation holds its own lock. */
    public static final class SyncWeakHashMap<K, V> extends WeakHashMap<K, V> {
        public SyncWeakHashMap() {}
        @Override public synchronized V get(Object k) { return super.get(k); }
        @Override public synchronized V put(K k, V v) { return super.put(k, v); }
        @Override public synchronized V remove(Object k) { return super.remove(k); }
        @Override public synchronized boolean containsKey(Object k) { return super.containsKey(k); }
        @Override public synchronized boolean containsValue(Object v) { return super.containsValue(v); }
        @Override public synchronized int size() { return super.size(); }
        @Override public synchronized boolean isEmpty() { return super.isEmpty(); }
        @Override public synchronized void clear() { super.clear(); }
        @Override public synchronized void putAll(Map<? extends K, ? extends V> m) { super.putAll(m); }
        @Override public synchronized V getOrDefault(Object k, V d) { return super.getOrDefault(k, d); }
        @Override public synchronized V putIfAbsent(K k, V v) { return super.putIfAbsent(k, v); }
        @Override public synchronized V computeIfAbsent(K k, Function<? super K, ? extends V> f) { return super.computeIfAbsent(k, f); }
        @Override public synchronized V computeIfPresent(K k, BiFunction<? super K, ? super V, ? extends V> f) { return super.computeIfPresent(k, f); }
        @Override public synchronized V compute(K k, BiFunction<? super K, ? super V, ? extends V> f) { return super.compute(k, f); }
        @Override public synchronized V merge(K k, V v, BiFunction<? super V, ? super V, ? extends V> f) { return super.merge(k, v, f); }
    }
}
