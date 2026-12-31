// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.chunkiter;

import dev.techperf.chunkiter.TickingChunks;
import net.minecraft.server.level.SimulationChunkTracker;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SimulationChunkTracker.class)
public class SimulationChunkTrackerMixin implements TickingChunks.Tracker {
    @Unique private int techperf$mods;

    @Inject(method = "setLevel(JI)V", at = @At("HEAD"))
    private void techperf$changed(long pos, int level, CallbackInfo ci) { techperf$mods++; }

    @Override public int techperf$mods() { return techperf$mods; }
}
