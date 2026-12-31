// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin;

import dev.techperf.compat.ModCompat;
import java.util.List;
import java.util.Set;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;

/**
 * Leaves out measuring-only mixins unless their flag is on. The random-number hooks in particular sit on every random
 * draw, and each call allocated a callback object even when the flag was off, which cost 6 to 10% on the farm tests.
 */
public final class TechPerfMixinPlugin implements IMixinConfigPlugin {
    @Override
    public boolean shouldApplyMixin(String target, String mixin) {
        // Testing aid: -Dtechperf.skipMixins=pkg.Name,pkg2. leaves those mixins out (suffix or package match).
        String skip = System.getProperty("techperf.skipMixins");
        if (skip != null) for (String k : skip.split(",")) if (!k.isEmpty() && (mixin.endsWith("." + k) || mixin.contains(".mixin." + k))) return false;
        // These replace whole methods, which can stop another mod that adds code to the same method from loading. Each works alone, so leave it out then.
        if (mixin.endsWith(".pathing.WalkNodeEvaluatorMixin")) return !ModCompat.changes("WalkNodeEvaluator", "getMobJumpHeight", "getFloorLevel", "getCachedPathType");
        if (mixin.endsWith(".chunkget.LevelFrontChunkMixin")) return !ModCompat.changes("Level", "getChunk");
        if (mixin.endsWith(".team.ScoreboardNoTeamsMixin")) return Boolean.getBoolean("techperf.teamFastPath") && !ModCompat.changes("Scoreboard", "getPlayersTeam");
        if (mixin.endsWith(".tnt.RandomRecordMixin")) return Boolean.getBoolean("techperf.verify");
        if (mixin.endsWith(".inside.InsideVerifyMixin")) return Boolean.getBoolean("techperf.verify");
        // Server Replay 3.7 (Arcade 0.15) rewrote GlobalEventHandler: the provider sets are CopyOnWriteArraySet and broadcast takes
        // (Event, long), so these hooks no longer fit and crash at start. Without them ArcadeBridge has no handler and never skips.
        if (mixin.contains(".mixin.hopper.")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("lithium");
        if (mixin.endsWith(".compat.ArcadeAsyncEventMixin")) return arcadeHasAsyncEvents();
        if (mixin.contains(".compat.Arcade")) return false;
        if (mixin.endsWith(".compat.ArcadeEventsMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("arcade-events-server");
        // VMP replaces ChunkMap.tick's entity tracking loop with its own faster one, so this memo has nothing to wrap.
        if (mixin.endsWith(".track.ChunkMapTickingRangeMixin")) return !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("vmp");
        // Moonrise replaces the chunk system and entity fluid pushing: dimension threads, the ticking-chunk list and the fluid push memo stay off.
        if (mixin.endsWith(".dimt.DimChunkCacheMixin") || mixin.endsWith(".fluid.EntityFlowMemoMixin") || mixin.contains(".chunkiter.")) return !net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("moonrise");
        if (mixin.contains(".compat.Arcade")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("arcade-event-registry");
        if (mixin.endsWith(".compat.ReplayRecorderMixin") || mixin.endsWith(".compat.ReplayOptimizerMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("arcade-replay");
        if (mixin.endsWith(".compat.CarpetLoggerMixin") || mixin.endsWith(".compat.CarpetLogCountMixin") || mixin.endsWith(".compat.CarpetProfilerMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet");
        if (mixin.endsWith(".compat.TisLoggerMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet-tis-addition");
        if (mixin.endsWith(".compat.CarpetHopperCounterMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet");
        if (mixin.endsWith(".compat.TisCounterMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet-tis-addition");
        if (mixin.endsWith(".compat.MicroTimingMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("carpet-tis-addition");
        if (mixin.endsWith(".compat.VanishManagerMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("vanish");
        if (mixin.endsWith(".compat.AppleSkinSyncMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("appleskin");
        if (mixin.endsWith(".compat.BalmLookupMixin")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("balm");
        if (mixin.contains(".compat.LayerBot")) return net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded(target.startsWith("dev.builderbot.") ? "builderbot" : "layerbot");
        if (mixin.endsWith(".measure.LegacyRandomMixin")) return Boolean.getBoolean("techperf.measureRandom");
        return true;
    }
    /** Arcade 0.15 and later (Server Replay 3.7), looked up without loading any of its classes. */
    private static boolean arcadeHasAsyncEvents() {
        ClassLoader cl = TechPerfMixinPlugin.class.getClassLoader();
        return cl.getResource("net/casual/arcade/events/threading/ThreadingStrategy.class") != null
                && cl.getResource("net/casual/arcade/events/server/entity/EntityStopTrackingEvent.class") != null;
    }
    @Override public void onLoad(String pkg) { dev.techperf.TechPerfConfig.applyOptions(); ModCompat.init(); dev.techperf.compat.ModReading.early(); }
    @Override public String getRefMapperConfig() { return null; }
    @Override public void acceptTargets(Set<String> mine, Set<String> others) {}
    @Override public List<String> getMixins() { return null; }
    @Override public void preApply(String t, ClassNode c, String m, IMixinInfo i) {}
    @Override public void postApply(String t, ClassNode c, String m, IMixinInfo i) {}
}
