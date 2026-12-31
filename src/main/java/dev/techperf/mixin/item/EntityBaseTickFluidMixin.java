// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.collide.RestItem;
import dev.techperf.util.Verify;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityFluidInteraction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** The fluid check at the start of the tick, for items that lie still (see RestingItemMixin). */
@Mixin(Entity.class)
public abstract class EntityBaseTickFluidMixin {
    @Shadow @Final protected EntityFluidInteraction fluidInteraction;

    @WrapOperation(method = "baseTick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;updateFluidInteraction()Z"))
    private boolean techperf$dry(Entity self, Operation<Boolean> original) {
        if (!(self instanceof RestItem.Holder h) || !h.techperf$quiet()) return original.call(self);
        return Verify.ON ? RestItem.checkDry(self, original.call(self), ((FluidTrackersAccessor) fluidInteraction).techperf$trackers()) : false;
    }
}
