// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.measure;

import dev.techperf.measure.SharedRandomStats;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LegacyRandomSource.class)
public class LegacyRandomMixin {
    @Inject(method = "next", at = @At("HEAD"))
    private void techperf$draw(int bits, CallbackInfoReturnable<Integer> cir) {
        if (SharedRandomStats.ON && SharedRandomStats.current != null && (Object) this == SharedRandomStats.levelRandom) SharedRandomStats.onDraw();
    }
}
