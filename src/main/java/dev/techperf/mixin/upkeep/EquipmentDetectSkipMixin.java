// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import dev.techperf.upkeep.EquipEmpty;
import dev.techperf.util.Verify;
import java.util.Map;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class EquipmentDetectSkipMixin {
    @Shadow @Final protected EntityEquipment equipment;
    @Shadow @Final private Map<EquipmentSlot, ItemStack> lastEquipmentItems;
    // Only the plain EntityEquipment (players use a subclass whose slots read the inventory).
    /** Every lastEquipmentItems entry is ItemStack.EMPTY (true at construction; refreshed after each vanilla run). */
    @Unique private boolean techperf$lastEmpty = true;
    @Unique private boolean techperf$verifying;

    @Inject(method = "detectEquipmentUpdates", at = @At("HEAD"), cancellable = true)
    private void techperf$skipEmpty(CallbackInfo ci) {
        if (!EquipEmpty.ENABLED || this.techperf$verifying || !this.techperf$lastEmpty || this.equipment.getClass() != EntityEquipment.class || !((EquipEmpty.Holder) this.equipment).techperf$allEmpty()) return;
        if (Verify.ON) {
            boolean ok = true;
            for (EquipmentSlot s : EquipmentSlot.VALUES) ok &= this.lastEquipmentItems.get(s) == ItemStack.EMPTY && ((LivingEntity) (Object) this).getItemBySlot(s) == ItemStack.EMPTY;
            Verify.check("upkeep.equipEmpty", ok, this);
        }
        EquipEmpty.skips++;
        ci.cancel();
    }

    @Inject(method = "detectEquipmentUpdates", at = @At("RETURN"))
    private void techperf$afterRun(CallbackInfo ci) {
        boolean e = true;
        for (ItemStack s : this.lastEquipmentItems.values()) if (s != ItemStack.EMPTY) { e = false; break; }
        this.techperf$lastEmpty = e;
    }
}
