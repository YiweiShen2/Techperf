// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carpet TIS Addition's loggers: same as CarpetLoggerMixin, but before it switches a shared logger to chat mode. */
@Pseudo
@Mixin(targets = "carpettisaddition.logging.loggers.AbstractLogger", remap = false)
public abstract class TisLoggerMixin {
    @Inject(method = "actionWithLogger", at = @At("HEAD"), require = 1, remap = false)
    private void techperf$loggerWait(CallbackInfo ci) { DimThreads.shared("carpetLogger"); }
}
