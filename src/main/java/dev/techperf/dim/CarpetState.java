// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.dim;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Carpet and Carpet TIS Addition features that collect data into global tables while dimensions tick. While any of
 * them is in use, dimensions tick one after another as usual. Everything is read reflectively, so this works with
 * whichever of the two mods is installed; if a field cannot be read, the answer is "unsafe".
 */
final class CarpetState {
    private CarpetState() {}

    /** Loggers whose numbers are gathered outside the level ticks (HUD summaries); subscribing to them is fine. */
    private static final Set<String> HARMLESS_LOGGERS = Set.of("__tps", "__mobcaps", "__packets", "__memory", "__tickWarp", "__counter", "__xcounter", "__scounter", "__mobcapsLocal");

    /** Loggers that only build a chat message and send it through Logger.log, where CarpetLoggerMixin makes the dimension wait
     *  its turn. Not in the list: microTiming, movement, portalCreation (they read the current tick stage), ticket, lightQueue,
     *  entityIdCounter and lifetime (they collect data in tables of their own while dimensions tick). */
    private static final Set<String> WAITING_LOGGERS = Set.of("__tnt", "__projectiles", "__fallingBlocks", "__pathfinding", "__explosions",
            "__commandBlock", "__damage", "__item", "__xporb", "__phantom", "__raid", "__turtleEgg", "__wanderingTrader");
    private static boolean loggersWait, profilerLocked;

    private static boolean init;
    private static boolean carpet, tis;
    private static Field hopperCounters, scriptServer, scriptModules, tickHealth, testType, microTiming;
    private static Method trackingSpawns, lifetimeActive;
    private static Field chunkCounts;
    private static final List<Field> loggerFlags = new ArrayList<>();
    private static boolean broken;

    private static void init() {
        init = true;
        try {
            Class<?> settings = Class.forName("carpet.CarpetSettings");
            carpet = true;
            boolean hasTis = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet-tis-addition");
            loggersWait = ModGuards.hasHandler("carpet.logging.Logger", "techperf$loggerWait")
                    && ModGuards.hasHandler("carpet.logging.logHelpers.TNTLogHelper", "techperf$loggerWait")
                    && ModGuards.hasHandler("carpet.logging.logHelpers.ExplosionLogHelper", "techperf$loggerWait")
                    && (!hasTis || ModGuards.hasHandler("carpettisaddition.logging.loggers.AbstractLogger", "techperf$loggerWait"));
            profilerLocked = ModGuards.hasHandler("carpet.utils.CarpetProfiler", "techperf$profilerLock");
            hopperCounters = settings.getField("hopperCounters");
            Class<?> server = Class.forName("carpet.CarpetServer");
            scriptServer = server.getField("scriptServer");
            scriptModules = Class.forName("carpet.script.CarpetScriptServer").getField("modules");
            Class<?> prof = Class.forName("carpet.utils.CarpetProfiler");
            tickHealth = prof.getField("tick_health_requested");
            testType = prof.getDeclaredField("test_type");
            testType.setAccessible(true);
            Class<?> spawn = Class.forName("carpet.utils.SpawnReporter");
            trackingSpawns = spawn.getMethod("trackingSpawns");
            chunkCounts = spawn.getField("chunkCounts");
            addFlags("carpet.logging.LoggerRegistry");
        } catch (ClassNotFoundException e) {
            if (carpet) broken = true;
        } catch (Throwable t) {
            broken = true;
        }
        if (!carpet) return;
        try {
            Class<?> s = Class.forName("carpettisaddition.CarpetTISAdditionSettings");
            tis = true;
            microTiming = s.getField("microTiming");
            lifetimeActive = Class.forName("carpettisaddition.commands.lifetime.LifeTimeTracker").getMethod("isActivated");
            addFlags("carpettisaddition.logging.TISAdditionLoggerRegistry");
        } catch (ClassNotFoundException e) {
            if (tis) broken = true;
        } catch (Throwable t) {
            broken = true;
        }
    }

    private static void addFlags(String cls) throws ClassNotFoundException {
        for (Field f : Class.forName(cls).getFields())
            if (Modifier.isStatic(f.getModifiers()) && f.getType() == boolean.class && f.getName().startsWith("__") && !HARMLESS_LOGGERS.contains(f.getName())
                    && !(loggersWait && WAITING_LOGGERS.contains(f.getName())))
                loggerFlags.add(f);
    }

    /** Null when nothing global is being recorded, else a short reason. */
    static String unsafe(Iterable<net.minecraft.server.level.ServerLevel> levels) {
        if (!init) init();
        if (!carpet) return null;
        if (broken) return "unknownVersion";
        try {
            // hopperCounters: CarpetHopperCounterMixin makes counting wait its turn instead.
            for (Field f : loggerFlags) if (f.getBoolean(null)) return "logger" + f.getName();
            Object ss = scriptServer.get(null);
            if (ss != null && !((Map<?, ?>) scriptModules.get(ss)).isEmpty()) return "scarpetApps";
            if (!profilerLocked) {
                if (tickHealth.getInt(null) != 0) return "profiler";
                Object tt = testType.get(null);
                if (tt != null && !"NONE".equals(((Enum<?>) tt).name())) return "profiler";
            }
            if ((Boolean) trackingSpawns.invoke(null)) return "spawnTracking";
            // Carpet writes each dimension's chunk count into one shared HashMap every tick. Once every dimension has an
            // entry, those writes only replace values, which is safe from different threads.
            Map<?, ?> cc = (Map<?, ?>) chunkCounts.get(null);
            for (var l : levels) if (!cc.containsKey(l.dimension())) return "warmup";
            if (tis) {
                if (microTiming.getBoolean(null)) return "microTiming";
                if ((Boolean) lifetimeActive.invoke(null)) return "lifetimeTracker";
            }
            return null;
        } catch (Throwable t) {
            broken = true;
            return "unknownVersion";
        }
    }
}
