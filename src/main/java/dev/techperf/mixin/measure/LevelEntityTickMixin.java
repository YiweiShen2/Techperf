// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.measure;

import dev.techperf.measure.SharedRandomStats;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Level.class)
public class LevelEntityTickMixin {
    @Inject(method = "guardEntityTick", at = @At("HEAD"))
    private <T extends Entity> void techperf$start(Consumer<T> c, T e, CallbackInfo ci) {
        if (!SharedRandomStats.ON || ((Level) (Object) this).isClientSide()) return;
        SharedRandomStats.levelRandom = ((Level) (Object) this).getRandom();
        SharedRandomStats.current = e;
        SharedRandomStats.usedThisTick = false;
    }

    @Inject(method = "guardEntityTick", at = @At("RETURN"))
    private <T extends Entity> void techperf$end(Consumer<T> c, T e, CallbackInfo ci) {
        if (!SharedRandomStats.ON || SharedRandomStats.current != e) return;
        long[] s = SharedRandomStats.PER_TYPE.computeIfAbsent(e.getType().toShortString(), k -> new long[2]);
        s[0]++;
        if (SharedRandomStats.usedThisTick) s[1]++;
        SharedRandomStats.current = null;
    }
}
