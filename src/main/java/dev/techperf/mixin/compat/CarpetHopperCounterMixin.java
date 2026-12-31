// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carpet's wool hopper counters are one server-wide table. A dimension on its own thread that reaches a counter waits
 * here until the dimensions before it have finished, then counts in vanilla order. Dimensions without counters never
 * wait, so hopperCounters no longer has to stop dimension threads.
 */
@Pseudo
@Mixin(targets = "carpet.helpers.HopperCounter", remap = false)
public abstract class CarpetHopperCounterMixin {
    @Inject(method = "add(Lnet/minecraft/server/MinecraftServer;Lnet/minecraft/world/item/ItemStack;)V", at = @At("HEAD"), require = 0, remap = false)
    private void techperf$serialize(CallbackInfo ci) { DimThreads.shared("hopperCounter"); }
}
