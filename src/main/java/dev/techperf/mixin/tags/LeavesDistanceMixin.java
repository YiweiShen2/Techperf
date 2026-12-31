// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tags;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.tags.StateTagBits;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;

/** Leaf distance cascades: each neighbour's distance value remembered per block state (dropped on tag reload). */
@Mixin(LeavesBlock.class)
public abstract class LeavesDistanceMixin {
    @WrapMethod(method = "getDistanceAt")
    private static int techperf$distance(BlockState s, Operation<Integer> original) {
        if (!StateTagBits.LEAF_DIST || !StateTagBits.ENABLED) return original.call(s);
        return StateTagBits.leafDistance(s, () -> original.call(s));
    }
}
