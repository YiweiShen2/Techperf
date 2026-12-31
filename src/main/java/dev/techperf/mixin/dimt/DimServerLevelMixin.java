// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;
import dev.techperf.dim.*;

import dev.techperf.dim.DimThreads;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ServerLevel.class)
public abstract class DimServerLevelMixin implements DimThreads.LevelHooks {
    @Shadow @Final private ServerChunkCache chunkSource;
    @Shadow @Final private net.minecraft.server.players.SleepStatus sleepStatus;
    @Shadow @Final private java.util.List<net.minecraft.server.level.ServerPlayer> players;

    /**
     * 26.4: weather and clocks are server-wide. A level other than the first writes them at the start of its tick
     * only if it can have weather (it then advances the shared weather) or if enough of its players are asleep (it then
     * moves the shared clock to morning and may reset the weather). The first level has done both before lanes start.
     */
    @Override public String techperf$writesServerState(int weatherLevels) {
        ServerLevel self = (ServerLevel) (Object) this;
        if (self.canHaveWeather() && !techperf$weatherOnlyCounts(self, weatherLevels)) return "sharedWeather";
        int pct = self.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.PLAYERS_SLEEPING_PERCENTAGE);
        if (this.sleepStatus.areEnoughSleeping(pct) && this.sleepStatus.areEnoughDeepSleeping(pct, this.players)) return "sleepSkip";
        return null;
    }
    @Override public boolean techperf$hasWeather() { return ((ServerLevel) (Object) this).canHaveWeather(); }

    /**
     * True when advancing the weather this tick only counts its timers down: no level gets one to zero, the rain and
     * thunder of this level are not fading in or out, and so nothing is sent, drawn at random or seen by another level.
     * The count is the same whichever level goes first.
     */
    @Unique private static boolean techperf$weatherOnlyCounts(ServerLevel l, int levels) {
        var w = l.getWeatherData();
        boolean rain = w.isRaining(), thunder = w.isThundering();
        DimWeatherAccessor a = (DimWeatherAccessor) l;
        float r = rain ? 1.0F : 0.0F, t = thunder ? 1.0F : 0.0F;
        if (a.techperf$rain() != r || a.techperf$rainBefore() != r || a.techperf$thunder() != t || a.techperf$thunderBefore() != t) return false;
        if (!l.getGameRules().get(net.minecraft.world.level.gamerules.GameRules.ADVANCE_WEATHER)) return true;
        if (w.getClearWeatherTime() > 0) return w.getClearWeatherTime() > levels && !rain && !thunder;
        return w.getThunderTime() > levels && w.getRainTime() > levels;
    }

    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "advanceWeatherCycle")
    private void techperf$oneAtATime(com.llamalad7.mixinextras.injector.wrapoperation.Operation<Void> original) {
        if (!DimThreads.concurrentPhase) { original.call(); return; }
        synchronized (DimThreads.WEATHER) { original.call(); }
    }

    @Unique private final java.util.Set<net.minecraft.world.level.block.entity.BlockEntity> techperf$commandBlockSet =
            java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());

    @Override public void techperf$setOwnerThread(Thread t) {
        ((DimLevelThread) this).techperf$setThread(t);
        ((DimChunkThread) this.chunkSource).techperf$setMainThread(t);
    }

    @Override public int techperf$commandBlocks() { return this.techperf$commandBlockSet.size(); }
    @Override public int techperf$nonLocalCommandBlocks() {
        if (!DimThreads.LOCAL_CMDS) return this.techperf$commandBlockSet.size();
        int n = 0;
        for (net.minecraft.world.level.block.entity.BlockEntity be : this.techperf$commandBlockSet)
            if (!(be instanceof net.minecraft.world.level.block.entity.CommandBlockEntity cb) || !DimThreads.isLocalCommand(cb.getCommandBlock().getCommand())) n++;
        return n;
    }
    @Override public void techperf$trackCommandBlock(net.minecraft.world.level.block.entity.BlockEntity be, boolean add) {
        if (add) this.techperf$commandBlockSet.add(be); else this.techperf$commandBlockSet.remove(be);
    }
    @Override public java.util.List<net.minecraft.world.level.block.entity.BlockEntity> techperf$commandBlockList() { return new java.util.ArrayList<>(this.techperf$commandBlockSet); }

    @Unique private DimEntityLookup techperf$lookup() {
        return (DimEntityLookup) ((DimEntityManagerAccessor) (Object) ((ServerLevelEntityAccessor) this).techperf$entityManager()).techperf$visibleStorage();
    }

    @Override public Object techperf$lookupLock() { return techperf$lookup(); }
    @Override public DimEntityLookup techperf$entityLookup() { return techperf$lookup(); }

    @com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod(method = "getEntityInAnyDimension")
    private Entity techperf$anyDimension(UUID uuid, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Entity> original) {
        if (!DimThreads.inConcurrentLane()) return original.call(uuid);
        Entity own = ((ServerLevel) (Object) this).getEntity(uuid);
        if (own != null) return own;
        return DimThreads.anyDimension((ServerLevel) (Object) this, uuid, () -> original.call(uuid));
    }

    /** The start point: right after the time update and scheduled functions, before the scheduled block ticks. */
    @Inject(method = "tick", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;push(Ljava/lang/String;)V", args = "ldc=tickPending"))
    private void techperf$startLanes(BooleanSupplier hasTime, CallbackInfo ci) {
        DimThreads.startPoint((ServerLevel) (Object) this, hasTime);
    }

    /** After the scheduled block and fluid ticks: lanes held back for command blocks start here. */
    @Inject(method = "tick", at = @At(value = "INVOKE_STRING", target = "Lnet/minecraft/util/profiling/ProfilerFiller;popPush(Ljava/lang/String;)V", args = "ldc=raid"), require = 0)
    private void techperf$afterScheduledTicks(BooleanSupplier hasTime, CallbackInfo ci) {
        DimThreads.afterScheduledTicks((ServerLevel) (Object) this);
    }

    /** Point-of-interest updates are posted to the server, which runs them straight away on its own thread. They only
     *  touch this level's POI data, so a level on its own thread runs them straight away too. */
    @Inject(method = "updatePOIOnBlockStateChange", at = @At("HEAD"))
    private void techperf$poiStart(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState a, net.minecraft.world.level.block.state.BlockState b, CallbackInfo ci) {
        if (DimThreads.isLaneThread()) DimThreads.IN_POI.set(Boolean.TRUE);
    }

    @Inject(method = "updatePOIOnBlockStateChange", at = @At("RETURN"))
    private void techperf$poiEnd(net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.state.BlockState a, net.minecraft.world.level.block.state.BlockState b, CallbackInfo ci) {
        DimThreads.IN_POI.remove();
    }

    @Inject(method = "addEntity", at = @At("HEAD"))
    private void techperf$addEntity(Entity e, CallbackInfoReturnable<Boolean> cir) {
        if (DimThreads.concurrentPhase && Thread.currentThread() != ((DimLevelThread) this).techperf$thread())
            DimThreads.foreignAccess((ServerLevel) (Object) this, "addEntity");
    }
}
