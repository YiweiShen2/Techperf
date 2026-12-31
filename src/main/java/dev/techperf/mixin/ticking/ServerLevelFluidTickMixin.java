// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ticking;

import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.util.Verify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * In the vanilla random-tick loop (used by Lithium for sections with many ticking blocks), every sampled block's fluid is
 * asked whether it random-ticks. A section whose ticking-fluid count is 0 has no such fluid, so the answer is "no" without
 * looking. The count is read on every sample, so a block's own random tick changing the section is still seen.
 * The check draws no random numbers. Off with -Dtechperf.noFluidTickSkip.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelFluidTickMixin {
    @Unique private static final boolean ENABLED = !Boolean.getBoolean("techperf.noFluidTickSkip");

    @Redirect(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/material/FluidState;isRandomlyTicking()Z"))
    private boolean techperf$fluidTick(FluidState fluid, @Local LevelChunkSection section) {
        if (ENABLED && !section.isRandomlyTickingFluids()) {
            if (Verify.ON) Verify.check("tick.fluidSkip", !fluid.isRandomlyTicking(), fluid);
            return false;
        }
        return fluid.isRandomlyTicking();
    }
}
