// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.alloc;

import net.minecraft.world.entity.MobCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Per-chunk mob counts as an int array instead of a hash map with a lambda per add. Same counts, same answers. */
@Mixin(targets = "net.minecraft.world.level.LocalMobCapCalculator$MobCounts")
public class MobCountsMixin {
    @Unique private final int[] techperf$counts = new int[MobCategory.values().length];

    @Inject(method = "add", at = @At("HEAD"), cancellable = true)
    private void techperf$add(MobCategory category, CallbackInfo ci) {
        this.techperf$counts[category.ordinal()]++;
        ci.cancel();
    }

    @Inject(method = "canSpawn", at = @At("HEAD"), cancellable = true)
    private void techperf$canSpawn(MobCategory category, CallbackInfoReturnable<Boolean> cir) {
        cir.setReturnValue(this.techperf$counts[category.ordinal()] < category.getMaxInstancesPerChunk());
    }
}
