// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tnt;

import dev.techperf.tnt.ExplosionRays;
import dev.techperf.util.Verify;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Verifier only: records the draws the original explosion code makes, so the parallel code can replay them. */
@Mixin(LegacyRandomSource.class)
public class RandomRecordMixin {
    @Inject(method = "next", at = @At("RETURN"))
    private void techperf$record(int bits, CallbackInfoReturnable<Integer> cir) {
        if (!Verify.ON) return;
        ExplosionRays.Recorder r = ExplosionRays.Recorder.CURRENT.get();
        if (r == null || r.target != (Object) this || r.n < 0) return;
        if (bits == 24 && r.n < r.draws.length) r.draws[r.n++] = cir.getReturnValueI();
        else r.n = -100000;   // an unexpected draw: the verifier reports it
    }
}
