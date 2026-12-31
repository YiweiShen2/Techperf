// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.dim.DimThreads;
import net.casual.arcade.replay.util.ReplayOptimizerUtils;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Runs inside ReplayRecorder.record, under its lock (see {@link ReplayRecorderMixin}): must not wait for another dimension. */
@Pseudo
@Mixin(value = ReplayOptimizerUtils.class, remap = false)
public abstract class ReplayOptimizerMixin {
    @WrapOperation(method = "shouldIgnorePacket", remap = false, at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;isSameThread()Z"))
    private boolean techperf$laneIsServerThread(MinecraftServer server, Operation<Boolean> original) {
        return DimThreads.isLaneThread() || original.call(server);
    }
}
