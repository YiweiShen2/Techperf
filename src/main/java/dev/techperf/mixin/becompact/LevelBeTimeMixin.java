// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.becompact;

import dev.techperf.util.Verify;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Debug only (-Dtechperf.beTime): logs block entity passes slower than 5 ms. */
@Mixin(Level.class)
public abstract class LevelBeTimeMixin {
    @Unique private static final boolean ON = Boolean.getBoolean("techperf.beTime");
    @Unique private long techperf$t0;

    @Inject(method = "tickBlockEntities", at = @At("HEAD"))
    private void techperf$start(CallbackInfo ci) { if (ON) techperf$t0 = System.nanoTime(); }

    @Inject(method = "tickBlockEntities", at = @At("TAIL"))
    private void techperf$end(CallbackInfo ci) {
        if (!ON) return;
        long ns = System.nanoTime() - techperf$t0;
        if (ns > 5_000_000L) Verify.LOG.info("[techperf betime] {} block entity pass took {} ms", ((Level) (Object) this).dimension().identifier(), ns / 1_000_000.0);
    }
}
