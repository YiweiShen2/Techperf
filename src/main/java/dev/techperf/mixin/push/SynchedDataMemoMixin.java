// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import dev.techperf.push.PushMemo;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.SyncedDataHolder;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Health and the shared flags (fall flying) feed isPushable: drop the pushable memo whenever one of those synched values actually changes. */
@Mixin(SynchedEntityData.class)
public class SynchedDataMemoMixin {
    @Shadow @Final private SyncedDataHolder entity;

    @Inject(method = "set(Lnet/minecraft/network/syncher/EntityDataAccessor;Ljava/lang/Object;Z)V", at = @At(value = "INVOKE", target = "Lnet/minecraft/network/syncher/SynchedEntityData$DataItem;setValue(Ljava/lang/Object;)V"))
    private void techperf$dropPushMemo(EntityDataAccessor<?> key, Object value, boolean force, CallbackInfo ci) {
        // isSleeping (the AWAKE flag) reads only the sleeping position.
        // isPushable reads only health (LivingEntity) and the shared flags (fall flying) from synched data.
        if ((key == dev.techperf.push.DataIds.health() || key == dev.techperf.push.DataIds.flags() || key == dev.techperf.push.DataIds.sleep()) && this.entity instanceof Entity e) PushMemo.invalidate(e);
        if (this.entity instanceof dev.techperf.collide.RestItem.Holder item) item.techperf$dataChanged();
    }

}
