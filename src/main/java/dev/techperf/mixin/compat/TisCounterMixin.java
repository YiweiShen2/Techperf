// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Carpet TIS Addition's xp and supplier counters (hopperXpCounters, supplierCounters): same as CarpetHopperCounterMixin. */
@Pseudo
@Mixin(targets = "carpettisaddition.commands.common.counter.DyeCounter", remap = false)
public abstract class TisCounterMixin {
    @Inject(method = "addForKey(Lcarpettisaddition/commands/common/counter/DyeCounterKey;J)V", at = @At("HEAD"), require = 0, remap = false)
    private void techperf$serialize(CallbackInfo ci) { DimThreads.shared("tisCounter"); }
}
