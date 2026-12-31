// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tags;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.tags.StateTagBits;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Fence/wall/climbable tag checks in Entity movement read StateTagBits. */
@Mixin(Entity.class)
public abstract class EntityTagBitsMixin {
    @WrapOperation(method = {"getOnPos(F)Lnet/minecraft/core/BlockPos;", "isStateClimbable"}, require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean techperf$bits(BlockState s, TagKey<Block> tag, Operation<Boolean> original) {
        int bit;
        if (!StateTagBits.ENABLED || (bit = StateTagBits.bitOf(tag)) == 0) return original.call(s, tag);
        return StateTagBits.is(s, bit, tag);
    }
}
