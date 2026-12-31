// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carpet's chat loggers. A dimension on its own thread that has something to log waits here until the dimensions before
 * it have finished, so messages arrive in vanilla order. Dimensions with nothing to log never wait. Which loggers this
 * is enough for is listed in CarpetState; the others still make dimensions tick one after another.
 */
@Pseudo
@Mixin(targets = "carpet.logging.Logger", remap = false)
public abstract class CarpetLoggerMixin {
    @Inject(method = {"log(Lcarpet/logging/Logger$lMessage;)V", "log(Lcarpet/logging/Logger$lMessageIgnorePlayer;)V", "log(Ljava/util/function/Supplier;)V"},
            at = @At("HEAD"), require = 3, remap = false)
    private void techperf$loggerWait(CallbackInfo ci) { DimThreads.shared("carpetLogger"); }
}
