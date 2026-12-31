// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.techperf.dim.*;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Hooks the "is this the level's own thread?" check that vanilla (and Lithium's version) does at the start of every
 * chunk lookup. If another thread is asking while levels overlap, it is handed to DimThreads, which either lends it the
 * level (when that is safe) or reports the access; either way the check then passes as on the owner thread.
 */
@Mixin(value = ServerChunkCache.class, priority = 1100)   // after Lithium, whose getChunk replaces vanilla's
public abstract class DimChunkCacheMixin implements DimChunkThread {
    @Shadow @Final @Mutable Thread mainThread;
    @Shadow @Final ServerLevel level;

    @Override public void techperf$setMainThread(Thread t) { this.mainThread = t; }

    @ModifyExpressionValue(method = {"getChunk(IILnet/minecraft/world/level/chunk/status/ChunkStatus;Z)Lnet/minecraft/world/level/chunk/ChunkAccess;", "getChunkNow", "getChunkFuture"},
            at = @At(value = "INVOKE", target = "Ljava/lang/Thread;currentThread()Ljava/lang/Thread;"), require = 3)
    private Thread techperf$check(Thread current) {
        if (DimThreads.concurrentPhase && current != this.mainThread) DimThreads.foreignAccess(this.level, "chunk");
        return current;
    }
}
