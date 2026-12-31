// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import dev.techperf.chunkiter.TickingChunks;
import dev.techperf.compat.ArcadeBridge;
import dev.techperf.dim.DimLevelThread;
import dev.techperf.mixin.chunkiter.DistanceManagerAccessor;
import dev.techperf.tnt.BlockEpoch;
import dev.techperf.util.Verify;
import java.lang.annotation.Annotation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.border.WorldBorder;

/**
 * What the short tick of a sleeping item needs to know about its level. An item sleeps when its last full tick found
 * nothing around it (see {@link RestItem}) and left it where it was. While nothing it depends on has changed, a tick of
 * such an item only counts: age, pickup delay, tick count and the small fall-and-land cycle of its speed. Every
 * 40th tick (when it looks for items to merge with) and whenever anything changed it does a full tick.
 *
 * Conditions that hold for a whole level are folded into one {@link #stamp}: the border, which chunks tick, chunks loading
 * and unloading, and boats or shulkers entering or leaving a section.
 */
public final class ItemSleep {
    public interface Holder { ItemSleep techperf$itemSleep(); }
    public interface Sleeper extends RestItem.Holder {
        /** One tick of a sleeping item; false when it needs a full tick. */
        boolean techperf$sleepTick(ItemSleep level);
        int techperf$sleptAt();
    }

    public static long slept;
    /** Bumped when a boat, shulker or other solid entity enters or leaves a section of any level. */
    public static final AtomicInteger SOLID = new AtomicInteger();
    /** Bumped when a chunk of any level is loaded or unloaded. */
    public static final AtomicInteger CHUNKS = new AtomicInteger();

    private final ServerLevel level;
    public ItemSleep(ServerLevel level) { this.level = level; }

    public int stamp, tickNo;
    public boolean allowed;
    private int solid, chunks, sim;
    private double minX, minZ, maxX, maxZ;
    private boolean usable;
    private TickingChunks.Tracker tracker;

    /** Before the entities of this level tick. */
    public void begin() {
        tickNo++;
        allowed = RestItem.ON && RestItem.SLEEP && level.tickRateManager().runsNormally() && Others.calm();
        if (tracker == null) tracker = (TickingChunks.Tracker) ((DistanceManagerAccessor) level.getChunkSource().chunkMap.getDistanceManager()).techperf$tracker();
        WorldBorder b = level.getWorldBorder();
        double x0 = b.getMinX(), z0 = b.getMinZ(), x1 = b.getMaxX(), z1 = b.getMaxZ();
        if (x0 != minX || z0 != minZ || x1 != maxX || z1 != maxZ) { minX = x0; minZ = z0; maxX = x1; maxZ = z1; stamp++; }
        boolean u = level.dragonParts().isEmpty() && Thread.currentThread() == ((DimLevelThread) level).techperf$thread();
        if (u != usable) { usable = u; stamp++; }
    }

    /** The stamp now, after looking whether anything changed since the last item asked. */
    public int now() {
        int s = SOLID.getPlain(), c = CHUNKS.getPlain(), m = tracker.techperf$mods();
        if (s != solid || c != chunks || m != sim) { solid = s; chunks = c; sim = m; stamp++; }
        return stamp;
    }

    /** Whether this item's last tick was a sleeping one and its chunk still ticks. */
    public boolean asleep(Sleeper e) { return e.techperf$sleptAt() == tickNo && tracker != null && tracker.techperf$mods() == sim; }

    /** For the report. */
    public static String state() { return !RestItem.SLEEP ? "off (setting)" : Others.why == null ? "on, " + slept + " short ticks" : "paused: " + Others.why; }

    public static ItemSleep of(ServerLevel level) { return ((Holder) level).techperf$itemSleep(); }

    /** Other mods that do something in an item's tick. While one of them is at work, or for a mod not known here, items tick in full. */
    private static final class Others {
        static volatile String why;
        private static boolean ready, off;
        private static Field tickHealth, tisNoSkip, tisMovement, tisMicro, scriptServer, scriptModules;
        private static Method serverCoreConfig, serverCoreRange, serverCoreEnabled;
        private static final List<String> KNOWN = List.of("dev.techperf.", "carpet.", "carpettisaddition.", "carpetamsaddition.", "net.fabricmc.", "com.serilum.", "com.natamus.",
                "net.caffeinemc.", "me.wesley1808.servercore.", "fi.dy.masa.", "net.casual.arcade.", "me.drex.", "me.steinborn.krypton.", "dev.dubhe.gugle.",
                "com.moulberry.axiom.", "ca.spottedleaf.", "me.lucko.", "xaero.", "de.maxhenkel.", "malte0811.ferritecore.", "ch.endte.syncmatica.", "me.senseiwells.", "dev.layerbot.", "dev.builderbot.");

        static boolean calm() {
            if (!ready) { ready = true; init(); }
            if (off) return false;
            try {
                String w = !ArcadeBridge.itemTickUnheard() ? "a mod listens to entity ticks (Arcade)"
                        : tickHealth != null && tickHealth.getInt(null) != 0 ? "Carpet's profiler runs"
                        : scriptServer != null && !noApps(scriptServer.get(null)) ? "a Scarpet app is loaded"
                        : tisNoSkip != null && (tisNoSkip.getBoolean(null) || tisMovement.getBoolean(null) || tisMicro.getBoolean(null)) ? "a TIS item rule or movement logger is on"
                        : serverCoreConfig != null && (Boolean) serverCoreEnabled.invoke(serverCoreRange.invoke(serverCoreConfig.invoke(null))) ? "ServerCore's activation range is on" : null;
                why = w;
                return w == null;
            } catch (Throwable t) { return off(String.valueOf(t)); }
        }

        private static boolean noApps(Object server) throws IllegalAccessException { return server == null || ((Map<?, ?>) scriptModules.get(server)).isEmpty(); }

        private static boolean off(String why) {
            off = true;
            Others.why = why;
            Verify.LOG.info("[techperf] sleeping items: off ({}); dropped items tick in full", why);
            return false;
        }

        private static void init() {
            FabricLoader fl = FabricLoader.getInstance();
            try {
                TreeSet<String> strangers = new TreeSet<>(dev.techperf.compat.ModCompat.itemTickChanges());
                strangers(ItemEntity.class, strangers);
                strangers(Entity.class, strangers);
                if (!strangers.isEmpty() && !Boolean.getBoolean("techperf.itemSleepAnyMod")) { off("not known here: " + strangers); return; }
                if (fl.isModLoaded("carpet")) {
                    tickHealth = Class.forName("carpet.utils.CarpetProfiler").getField("tick_health_requested");
                    scriptServer = Class.forName("carpet.CarpetServer").getField("scriptServer");
                    scriptModules = Class.forName("carpet.script.CarpetScriptServer").getField("modules");
                }
                if (fl.isModLoaded("carpet-tis-addition")) {
                    Class<?> s = Class.forName("carpettisaddition.CarpetTISAdditionSettings");
                    tisMovement = Class.forName("carpettisaddition.logging.TISAdditionLoggerRegistry").getField("__movement");
                    tisMicro = s.getField("microTiming");
                    tisNoSkip = s.getField("itemEntitySkipMovementDisabled");
                }
                if (fl.isModLoaded("servercore")) {
                    serverCoreRange = Class.forName("me.wesley1808.servercore.common.config.MainConfig").getMethod("activationRange");
                    serverCoreEnabled = serverCoreRange.getReturnType().getMethod("enabled");
                    serverCoreConfig = Class.forName("me.wesley1808.servercore.common.config.Config").getMethod("get");
                }
            } catch (Throwable t) { off(String.valueOf(t)); }
        }

        /** Mixins of mods this was not checked with. */
        private static void strangers(Class<?> c, TreeSet<String> out) throws ReflectiveOperationException {
            for (Method m : c.getDeclaredMethods()) if (m.getName().matches("(handler|redirect|wrap|modify|localvar|constant|args).*[$].*")) for (Annotation a : m.getAnnotations()) {
                if (!a.annotationType().getSimpleName().equals("MixinMerged")) continue;
                String mixin = String.valueOf(a.annotationType().getMethod("mixin").invoke(a));
                if (KNOWN.stream().noneMatch(mixin::startsWith) && !dev.techperf.compat.ModCompat.wasRead(mixin)) out.add(mixin);
            }
        }
    }
}
