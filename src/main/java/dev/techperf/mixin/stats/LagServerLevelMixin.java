// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.stats;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.stats.LagFinder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;

/** /techperf lag: times each entity (with its passengers) and each scheduled block tick while a measurement runs. */
@Mixin(ServerLevel.class)
public abstract class LagServerLevelMixin {
    @WrapMethod(method = "tickNonPassenger")
    private void techperf$timeEntity(Entity e, Operation<Void> original) {
        if (!LagFinder.on()) { original.call(e); return; }
        long t0 = System.nanoTime();
        original.call(e);
        LagFinder.entity((ServerLevel) (Object) this, e, System.nanoTime() - t0);
    }

    @WrapMethod(method = "tickBlock")
    private void techperf$timeBlockTick(BlockPos pos, Block b, Operation<Void> original) {
        if (!LagFinder.on()) { original.call(pos, b); return; }
        long t0 = System.nanoTime();
        original.call(pos, b);
        LagFinder.blockTick((ServerLevel) (Object) this, pos, b, System.nanoTime() - t0);
    }
}
