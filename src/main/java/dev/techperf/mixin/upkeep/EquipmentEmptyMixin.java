// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import dev.techperf.upkeep.EquipEmpty;
import java.util.EnumMap;
import net.minecraft.world.entity.EntityEquipment;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Tracks whether every slot holds the ItemStack.EMPTY instance (items only changes in these methods). */
@Mixin(EntityEquipment.class)
public class EquipmentEmptyMixin implements EquipEmpty.Holder {
    @Shadow @Final private EnumMap<EquipmentSlot, ItemStack> items;
    @Unique private boolean techperf$empty;

    @Override public boolean techperf$allEmpty() { return this.techperf$empty; }

    @Unique private void techperf$recount() {
        boolean e = true;
        for (ItemStack s : this.items.values()) if (s != ItemStack.EMPTY) { e = false; break; }
        this.techperf$empty = e;
    }

    @Inject(method = "<init>(Ljava/util/EnumMap;)V", at = @At("RETURN"))
    private void techperf$init(EnumMap<EquipmentSlot, ItemStack> map, CallbackInfo ci) { this.techperf$recount(); }
    @Inject(method = "set", at = @At("RETURN"))
    private void techperf$set(EquipmentSlot slot, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) { this.techperf$recount(); }
    @Inject(method = {"setAll", "clear"}, at = @At("RETURN"))
    private void techperf$bulk(CallbackInfo ci) { this.techperf$recount(); }
}
