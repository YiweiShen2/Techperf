// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.redstone;

import dev.techperf.redstone.OutSignalMemo;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Any chunk loading or unloading can change what the comparator scan would see at a chunk edge. */
@Mixin(LevelChunk.class)
public class ChunkLoadEpochMixin {
    @Inject(method = "setLoaded", at = @At("HEAD"))
    private void techperf$loadedChanged(boolean loaded, CallbackInfo ci) { OutSignalMemo.bump(); dev.techperf.collide.ItemSleep.CHUNKS.incrementAndGet(); }
}
