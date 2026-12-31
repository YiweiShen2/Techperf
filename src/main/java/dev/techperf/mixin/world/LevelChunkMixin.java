// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.world;

import dev.techperf.pathing.LevelPathCacheHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Feeds section modification counters used to invalidate the shared path type cache. */
@Mixin(LevelChunk.class)
public abstract class LevelChunkMixin {
    @Shadow @Final Level level;

    // ModifyReturnValue: no CallbackInfoReturnable allocation per block change.
    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "setBlockState", at = @At("RETURN"))
    private BlockState techperf$onSet(BlockState old, BlockPos pos) {
        if (old != null && this.level instanceof ServerLevel sl) {
            ((LevelPathCacheHolder) sl).techperf$pathCache().epochs.bump(pos.getX() >> 4, pos.getY() >> 4, pos.getZ() >> 4);
            if (dev.techperf.redstone.WireMemo.ON) ((dev.techperf.redstone.WireMemo.Holder) sl).techperf$wireMemo().blockChanged(old, ((LevelChunk) (Object) this).getBlockState(pos));
            var spots = ((dev.techperf.shulker.AttachSpots.Holder) sl).techperf$attachSpotsIfUsed();
            if (spots != null) spots.blockChanged(pos, old, ((LevelChunk) (Object) this).getBlockState(pos));
        }
        return old;
    }

    @Inject(method = "setLoaded", at = @At("HEAD"))
    private void techperf$onLoaded(boolean loaded, CallbackInfo ci) {
        if (this.level instanceof ServerLevel sl) {
            LevelChunk self = (LevelChunk) (Object) this;
            var e = ((LevelPathCacheHolder) sl).techperf$pathCache().epochs;
            int cx = self.getPos().x(), cz = self.getPos().z();
            for (int sy = self.getMinSectionY(); sy <= self.getMaxSectionY(); sy++) e.bump(cx, sy, cz);
            var spots = ((dev.techperf.shulker.AttachSpots.Holder) sl).techperf$attachSpotsIfUsed();
            if (spots != null) spots.chunkLoadChanged(cx, cz);
        }
    }
}
