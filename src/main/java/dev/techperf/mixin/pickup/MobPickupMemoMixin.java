// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pickup;

import dev.techperf.pickup.PickupMemo;
import dev.techperf.util.Verify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Mob.class)
public abstract class MobPickupMemoMixin {
    @Unique private PickupMemo techperf$memo;
    /** The ground item's stack while vanilla pickUpItem runs for it (to record an EMPTY answer). */
    @Unique private ItemStack techperf$pending;

    @Inject(method = "pickUpItem", at = @At("HEAD"), cancellable = true)
    private void techperf$memoHead(ServerLevel level, ItemEntity item, CallbackInfo ci) {
        techperf$pending = null;
        if (!PickupMemo.ENABLED) return;
        Mob self = (Mob) (Object) this;
        if (!PickupMemo.eligible(self)) return;
        ItemStack cand = item.getItem();
        if (techperf$memo != null && techperf$memo.rejects(self, cand)) {
            PickupMemo.hits++;
            if (Verify.ON) PickupMemo.verify(self, cand, (MobPickupInvoker) self);
            ci.cancel();
            return;
        }
        techperf$pending = cand;
    }

    @Inject(method = "equipItemIfPossible", at = @At("RETURN"))
    private void techperf$memoResult(ServerLevel level, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
        ItemStack cand = techperf$pending;
        if (cand == null) return;
        techperf$pending = null;
        if (!cir.getReturnValue().isEmpty()) return;
        if (techperf$memo == null) techperf$memo = new PickupMemo();
        techperf$memo.store((Mob) (Object) this, cand);
    }

    @Inject(method = "pickUpItem", at = @At("RETURN"))
    private void techperf$memoTail(ServerLevel level, ItemEntity item, CallbackInfo ci) { techperf$pending = null; }
}
