// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.alloc;

import java.util.Map;
import java.util.function.Function;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** getInstance builds a new capturing lambda on every call. Reuse one; it does the same thing when the attribute is missing. */
@Mixin(AttributeMap.class)
public abstract class AttributeMapGetMixin {
    @Shadow @Final private Map<Holder<Attribute>, AttributeInstance> attributes;
    @Shadow @Final private AttributeSupplier supplier;
    @Shadow private void onAttributeModified(AttributeInstance instance) {}

    @Unique private Function<Holder<Attribute>, AttributeInstance> techperf$create;

    @Inject(method = "getInstance", at = @At("HEAD"), cancellable = true)
    private void techperf$getInstance(Holder<Attribute> attribute, CallbackInfoReturnable<AttributeInstance> cir) {
        AttributeInstance found = this.attributes.get(attribute);
        if (found != null) { cir.setReturnValue(found); return; }
        Function<Holder<Attribute>, AttributeInstance> f = this.techperf$create;
        if (f == null) {
            f = h -> this.supplier.createInstance(this::onAttributeModified, h);
            this.techperf$create = f;
        }
        cir.setReturnValue(this.attributes.computeIfAbsent(attribute, f));
    }
}
