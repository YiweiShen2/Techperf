// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.stats;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.stats.LagFinder;
import java.util.List;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** /techperf lag: times natural spawning in each chunk (ServerChunkCache.tickSpawningChunk) while a measurement runs. */
@Mixin(ServerChunkCache.class)
public abstract class LagSpawnMixin {
    @Shadow @Final net.minecraft.server.level.ServerLevel level;

    @WrapMethod(method = "tickSpawningChunk")
    private void techperf$timeSpawn(LevelChunk c, List<MobCategory> cats, NaturalSpawner.SpawnState st, Operation<Void> original) {
        if (!LagFinder.on()) { original.call(c, cats, st); return; }
        long t0 = System.nanoTime();
        original.call(c, cats, st);
        LagFinder.chunk(this.level, "chunk mob spawning", c.getPos().pack(), System.nanoTime() - t0);
    }
}
