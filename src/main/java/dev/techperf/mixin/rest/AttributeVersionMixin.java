// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.rest;

import dev.techperf.rest.RestMemo;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(AttributeMap.class)
public abstract class AttributeVersionMixin implements RestMemo.AttributeVersion {
    @Unique private int techperf$attributeVersion;

    @Override public int techperf$attributeVersion() { return techperf$attributeVersion; }

    @Inject(method = "onAttributeModified", at = @At("HEAD"))
    private void techperf$changed(AttributeInstance instance, CallbackInfo ci) { techperf$attributeVersion++; }
}
