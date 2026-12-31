// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carpet's tnt and explosions loggers number the explosions of a tick in one server-wide counter before they log. */
@Pseudo
@Mixin(targets = {"carpet.logging.logHelpers.TNTLogHelper", "carpet.logging.logHelpers.ExplosionLogHelper"}, remap = false)
public abstract class CarpetLogCountMixin {
    @Inject(method = {"onExploded(DDDJ)V", "onExplosionDone(J)V"}, at = @At("HEAD"), require = 1, remap = false)
    private void techperf$loggerWait(CallbackInfo ci) { DimThreads.shared("carpetLogger"); }
}
