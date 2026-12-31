// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.stats;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.stats.LagFinder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

/** /techperf lag: times each chunk's random ticks and weather (ServerLevel.tickChunk) while a measurement runs. */
@Mixin(ServerLevel.class)
public abstract class LagChunkMixin {
    @WrapMethod(method = "tickChunk")
    private void techperf$timeChunk(LevelChunk c, int speed, Operation<Void> original) {
        if (!LagFinder.on()) { original.call(c, speed); return; }
        long t0 = System.nanoTime();
        original.call(c, speed);
        LagFinder.chunk((ServerLevel) (Object) this, "chunk random ticks", c.getPos().pack(), System.nanoTime() - t0);
    }
}
