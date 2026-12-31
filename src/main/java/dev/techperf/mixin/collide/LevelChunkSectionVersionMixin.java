// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.collide;

import dev.techperf.collide.SectionVersion;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public class LevelChunkSectionVersionMixin implements SectionVersion, dev.techperf.collide.FreeSpace.Holder {
    @Unique private dev.techperf.collide.FreeSpace techperf$freeSpace;
    @Unique private int techperf$freeSpaceAsked;

    @Override public dev.techperf.collide.FreeSpace techperf$freeSpace() { return techperf$freeSpace; }
    @Override public void techperf$setFreeSpace(dev.techperf.collide.FreeSpace f) { techperf$freeSpace = f; }
    @Override public int techperf$freeSpaceAsked() { return techperf$freeSpaceAsked++; }

    @Unique private int techperf$version;

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("HEAD"))
    private void techperf$bump(int x, int y, int z, BlockState state, boolean lock, CallbackInfoReturnable<BlockState> cir) {
        techperf$version++;
        dev.techperf.tnt.BlockEpoch.bump();
    }

    @Override public int techperf$version() { return techperf$version; }

    @Unique private int[] techperf$cells;

    @Override public int[] techperf$shapeCells(boolean create) {
        int[] c = techperf$cells;
        if (c == null && create) techperf$cells = c = new int[64];
        return c;
    }

    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private BlockState techperf$shapeChanged(BlockState old, int x, int y, int z, BlockState now, boolean lock) {
        int[] c = techperf$cells;
        dev.techperf.collide.FreeSpace f = techperf$freeSpace;
        if (f != null) f.changed(x & 15, y & 15, z & 15, now);
        if (c == null || dev.techperf.collide.CollideCache.sameCollisions(old, now)) return old;
        c[(x & 15) >> 2 | (z & 15) >> 2 << 2 | (y & 15) >> 2 << 4]++;
        return old;
    }
}
