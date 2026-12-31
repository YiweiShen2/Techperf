// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.chunkget;

import dev.techperf.chunkget.FrontChunk;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts every owner-thread chunk lookup and every cache clear (see FrontChunk). Priority after Lithium's overwrite. */
@Mixin(value = ServerChunkCache.class, priority = 1100)
public abstract class ChunkCacheSeqMixin implements FrontChunk.Seq {
    @Shadow @Final Thread mainThread;
    @Unique private int techperf$seq;

    @Override public int techperf$seq() { return this.techperf$seq; }
    @Override public Thread techperf$owner() { return this.mainThread; }

    @Inject(method = "getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", at = @At("HEAD"))
    private void techperf$countLookup(int x, int z, ChunkStatus s, boolean load, CallbackInfoReturnable<ChunkAccess> cir) {
        if (Thread.currentThread() == this.mainThread) this.techperf$seq++;
    }

    @Inject(method = "clearCache", at = @At("HEAD"))
    private void techperf$countClear(CallbackInfo ci) {
        this.techperf$seq++;
    }
}
