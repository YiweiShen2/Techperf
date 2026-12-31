// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.chunkiter;

import dev.techperf.chunkiter.TickingChunks;
import java.util.concurrent.Executor;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.Slice;

@Mixin(ChunkHolder.class)
public class ChunkHolderFutureMixin {
    @Inject(method = "updateFutures", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.PUTFIELD,
            target = "Lnet/minecraft/server/level/ChunkHolder;tickingChunkFuture:Ljava/util/concurrent/CompletableFuture;", shift = At.Shift.AFTER),
            require = 2)
    private void techperf$replaced(ChunkMap map, Executor executor, CallbackInfo ci) { TickingChunks.HOLDER_FUTURES.incrementAndGet(); }
}
