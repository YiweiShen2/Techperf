// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.world;

import dev.techperf.util.Verify;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(MinecraftServer.class)
public class MinecraftServerMixin {
    @org.spongepowered.asm.mixin.Unique private int techperf$ticks;

    @Inject(method = "tickServer", at = @At("HEAD"))
    private void techperf$tickStart(java.util.function.BooleanSupplier hasTime, CallbackInfo ci) {
        if (!dev.techperf.push.PushMemo.KEEP) dev.techperf.push.PushMemo.bump();
    }

    @Inject(method = "tickServer", at = @At("TAIL"))
    private void techperf$periodic(java.util.function.BooleanSupplier hasTime, CallbackInfo ci) {
        this.techperf$ticks++;
        dev.techperf.upkeep.HudAutoClear.tick((MinecraftServer) (Object) this, this.techperf$ticks);
        dev.techperf.stats.LagFinder.endOfTick((MinecraftServer) (Object) this);
        if (Verify.ON && this.techperf$ticks % 200 == 0) Verify.LOG.info("[techperf verify] {}", Verify.report());
        if (dev.techperf.measure.SharedRandomStats.ON && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf measure] {}", dev.techperf.measure.SharedRandomStats.report());
        if (dev.techperf.shulker.BlockFreeCache.STATS && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf shulker] {}", dev.techperf.shulker.BlockFreeCache.stats());
        if (dev.techperf.dim.DimStats.ON && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf dim] {}", dev.techperf.dim.DimStats.report());
        if (dev.techperf.dim.DimThreads.STATS && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf dimthreads] {}", dev.techperf.dim.DimThreads.stats());
        if (dev.techperf.tnt.ExplosionRays.STATS && this.techperf$ticks % 200 == 0) Verify.LOG.info("[techperf tnt] {}", dev.techperf.tnt.ExplosionRays.stats());
        if (Verify.ON && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf collide] hits={} stores={} newKeys={}", dev.techperf.collide.CollideCache.hits, dev.techperf.collide.CollideCache.stores, dev.techperf.collide.CollideCache.misses);
        if (Verify.ON && this.techperf$ticks % 1000 == 0) Verify.LOG.info("[techperf push] stackedSkips={} fastPush calls={} pushes={} skipped={} blockDrops={} pickupMemo={} pushMemo hits={} misses={}", dev.techperf.push.StackedPushSkip.skips, dev.techperf.push.FastPush.calls, dev.techperf.push.FastPush.pushes, dev.techperf.push.FastPush.skipped, dev.techperf.push.PushMemo.blockDrops, dev.techperf.pickup.PickupMemo.hits, dev.techperf.push.PushMemo.hits, dev.techperf.push.PushMemo.misses);
    }

    @Inject(method = "stopServer", at = @At("HEAD"))
    private void techperf$report(CallbackInfo ci) {
        if (Verify.ON) Verify.LOG.info("[techperf verify] {}", Verify.report());
        Verify.LOG.info("[techperf itemstats] restingHits={} restingStores={}", dev.techperf.collide.CollideCache.ncHits, dev.techperf.collide.CollideCache.ncStores);
        Verify.LOG.info("[techperf tntstats] openView open={} walked={} vanilla={}", dev.techperf.tnt.OpenView.open, dev.techperf.tnt.OpenView.walked, dev.techperf.tnt.OpenView.vanilla);
        dev.techperf.tnt.OpenView.clear();
        Verify.LOG.info("[techperf tntstats] seenMemo hits={} misses={} flow hits={} misses={} outSignal skips={} scans={} ncFails={}", dev.techperf.tnt.SeenMemo.hits, dev.techperf.tnt.SeenMemo.misses, dev.techperf.fluid.FlowMemo.hits, dev.techperf.fluid.FlowMemo.misses, dev.techperf.redstone.OutSignalMemo.skips, dev.techperf.redstone.OutSignalMemo.scans, dev.techperf.collide.CollideCache.ncFails);
        Verify.LOG.info("[techperf pushstats] fastPush calls={} pushes={} skipped={} blockDrops={} gather calls={} scanned={} hits={} memo hits={} misses={}", dev.techperf.push.FastPush.calls, dev.techperf.push.FastPush.pushes, dev.techperf.push.FastPush.skipped, dev.techperf.push.PushMemo.blockDrops, dev.techperf.push.SectionIndex.gCalls, dev.techperf.push.SectionIndex.gScanned, dev.techperf.push.SectionIndex.gHits, dev.techperf.push.PushMemo.hits, dev.techperf.push.PushMemo.misses);
        for (net.minecraft.server.level.ServerLevel l : ((net.minecraft.server.MinecraftServer) (Object) this).getAllLevels()) { dev.techperf.spawn.SpawnMemo m = ((dev.techperf.spawn.SpawnMemo.Holder) l).techperf$spawnMemo(); Verify.LOG.info("[techperf spawnstats] {} memo hits={} misses={}", l.dimension().identifier(), m.hits, m.misses); }
        Verify.LOG.info("[techperf newstats] solid hits={} asks={} builds={} attachSpots hits={} misses={}", dev.techperf.spawn.SolidMap.hits, dev.techperf.spawn.SolidMap.asks, dev.techperf.spawn.SolidMap.builds, dev.techperf.shulker.AttachSpots.hits, dev.techperf.shulker.AttachSpots.misses);
        Verify.LOG.info("[techperf cmdstats] uuidSkips={} snbt hits={} misses={} beCompact passes={} removed={}", dev.techperf.cmd.CmdFast.uuidSkips, dev.techperf.cmd.CmdFast.snbtHits, dev.techperf.cmd.CmdFast.snbtMisses, dev.techperf.becompact.BeCompact.passes, dev.techperf.becompact.BeCompact.removed);
    }
}
