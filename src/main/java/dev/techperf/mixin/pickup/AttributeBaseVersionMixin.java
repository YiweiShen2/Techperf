// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pickup;

import dev.techperf.pickup.PickupMemo;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AttributeInstance.class)
public abstract class AttributeBaseVersionMixin {
    @Inject(method = "setBaseValue", at = @At("HEAD"))
    private void techperf$bump(double v, CallbackInfo ci) { PickupMemo.ATTR_VERSION.incrementAndGet(); }
}
