// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ticking;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.techperf.ticking.TickMask;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LevelChunkSection.class)
public abstract class LevelChunkSectionTickMaskMixin implements TickMask.SectionHolder {
    @Shadow public abstract boolean isRandomlyTicking();
    @Unique private TickMask.ChunkHolder techperf$owner;
    @Unique private int techperf$index;

    @Override public void techperf$own(TickMask.ChunkHolder owner, int index) { techperf$owner = owner; techperf$index = index; }

    @ModifyReturnValue(method = "setBlockState(IIILnet/minecraft/world/level/block/state/BlockState;Z)Lnet/minecraft/world/level/block/state/BlockState;", at = @At("RETURN"))
    private BlockState techperf$afterSet(BlockState old) {
        TickMask.ChunkHolder o = techperf$owner;
        if (o != null) TickMask.changed(o, techperf$index, isRandomlyTicking());
        return old;
    }

    @Inject(method = "recalcBlockCounts", at = @At("TAIL"))
    private void techperf$afterRecalc(CallbackInfo ci) {
        TickMask.ChunkHolder o = techperf$owner;
        if (o != null) o.techperf$setDirty(true);
    }
}
