// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.stats;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.stats.LagFinder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** /techperf lag: times each ticking block entity while a measurement runs. */
@Mixin(Level.class)
public abstract class LagLevelMixin {
    @WrapOperation(method = "tickBlockEntities", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/entity/TickingBlockEntity;tick()V"), require = 0)
    private void techperf$timeBlockEntity(TickingBlockEntity be, Operation<Void> original) {
        if (!LagFinder.on() || !((Object) this instanceof ServerLevel sl)) { original.call(be); return; }
        LagFinder.timedTick(sl, be);
    }
}
