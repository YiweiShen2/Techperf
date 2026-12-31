// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.redstone;

import dev.techperf.redstone.OutSignalMemo;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A comparator appeared or disappeared somewhere: drop every remembered "no comparator here". */
@Mixin(LevelChunkSection.class)
public class ComparatorEpochMixin {
    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private void techperf$comparator(int x, int y, int z, BlockState state, boolean lock, CallbackInfoReturnable<BlockState> cir) {
        BlockState old = cir.getReturnValue();
        if (state.is(Blocks.COMPARATOR) != (old != null && old.is(Blocks.COMPARATOR))) OutSignalMemo.bump();
    }
}
