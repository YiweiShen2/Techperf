// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.dim.DimThreads;
import net.casual.arcade.replay.recorder.ReplayRecorder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Server Replay recordings while dimensions tick on their own threads. A recorder hands each packet to its own writer
 * thread, so recording never touches the game; only the recorder's own few fields need one thread at a time. A packet
 * can come from another dimension's thread (server-wide broadcasts), so record() takes the recorder's lock during split
 * ticks. Nothing inside record() may wait for another dimension while holding it, which is why its "is this the server
 * thread" question is answered without waiting. Starting, stopping, pausing and resuming wait for their turn first.
 */
@Pseudo
@Mixin(value = ReplayRecorder.class, remap = false)
public abstract class ReplayRecorderMixin {
    @Shadow public abstract boolean getPaused();

    @WrapMethod(method = "record", remap = false)
    private void techperf$recordLocked(Packet<?> packet, Operation<Void> original) {
        if (!DimThreads.concurrentPhase) { original.call(packet); return; }
        synchronized (this) { original.call(packet); }
    }

    @WrapOperation(method = "record", remap = false, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;isSameThread()Z"))
    private boolean techperf$laneIsServerThread(MinecraftServer server, Operation<Boolean> original) {
        return DimThreads.isLaneThread() || original.call(server);
    }

    @Inject(method = {"start", "stop(Z)Ljava/util/concurrent/CompletableFuture;"}, at = @At("HEAD"), remap = false)
    private void techperf$startStopInOrder(CallbackInfoReturnable<?> cir) { DimThreads.shared("replayRecorder"); }

    @Inject(method = "pause(Z)Z", at = @At("HEAD"), remap = false)
    private void techperf$pauseInOrder(CallbackInfoReturnable<?> cir) { if (!getPaused()) DimThreads.shared("replayRecorder"); }

    @Inject(method = "resume", at = @At("HEAD"), remap = false)
    private void techperf$resumeInOrder(CallbackInfoReturnable<?> cir) { if (getPaused()) DimThreads.shared("replayRecorder"); }
}
