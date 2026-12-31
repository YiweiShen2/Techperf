// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import java.util.function.Consumer;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Mob counting for natural spawning looks up the chunk of every entity in the dimension, every tick. Entities come
 * section by section, so most lookups ask for the same chunk as the one before. Nothing loads or unloads while the
 * count runs, so the last answer is reused for the same chunk: the same chunks are passed in the same order.
 */
@Mixin(NaturalSpawner.class)
public abstract class SpawnStateChunkMemoMixin {
    @Unique private static final boolean ON = !Boolean.getBoolean("techperf.noSpawnChunkMemo");

    @ModifyVariable(method = "createState", at = @At("HEAD"), argsOnly = true)
    private static NaturalSpawner.ChunkGetter techperf$memo(NaturalSpawner.ChunkGetter getter) {
        if (!ON) return getter;
        return new NaturalSpawner.ChunkGetter() {
            long last = Long.MIN_VALUE;
            LevelChunk chunk;
            final Consumer<LevelChunk> keep = c -> chunk = c;

            @Override
            public void query(long pos, Consumer<LevelChunk> consumer) {
                if (pos != last) { last = pos; chunk = null; getter.query(pos, keep); }
                else if (dev.techperf.util.Verify.ON) {
                    LevelChunk[] ref = new LevelChunk[1];
                    getter.query(pos, c -> ref[0] = c);
                    dev.techperf.util.Verify.check("spawn.chunkMemo", ref[0] == chunk, "pos=" + pos);
                }
                if (chunk != null) consumer.accept(chunk);
            }
        };
    }
}
