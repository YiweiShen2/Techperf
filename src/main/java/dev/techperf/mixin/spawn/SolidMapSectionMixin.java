// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.spawn.SolidMap;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(LevelChunkSection.class)
public abstract class SolidMapSectionMixin implements SolidMap.SectionHolder {
    @Unique private SolidMap techperf$solidOwner;
    @Unique private int techperf$solidIndex;
    @Override public void techperf$solidOwner(SolidMap map, int index) { techperf$solidOwner = map; techperf$solidIndex = index; }

    @Inject(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("HEAD"))
    private void techperf$solidSet(int x, int y, int z, BlockState state, boolean lock, CallbackInfoReturnable<BlockState> cir) {
        SolidMap m = techperf$solidOwner;
        if (m != null) m.changed((LevelChunkSection) (Object) this, techperf$solidIndex, x, y, z, state);
    }

    @Inject(method = "recalcBlockCounts", at = @At("TAIL"))
    private void techperf$solidRecalc(CallbackInfo ci) {
        SolidMap m = techperf$solidOwner;
        if (m != null) m.forget((LevelChunkSection) (Object) this, techperf$solidIndex);
    }
}
