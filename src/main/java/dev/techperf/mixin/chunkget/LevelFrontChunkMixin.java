// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.chunkget;

import dev.techperf.chunkget.FrontChunk;
import dev.techperf.util.Verify;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkSource;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Unique;

/** See FrontChunk. Only the owner thread of the level's chunk cache reads or writes the entry. */
@Mixin(value = Level.class, priority = 1100)
public abstract class LevelFrontChunkMixin {

    @Unique private FrontChunk.Seq techperf$src;
    @Unique private long techperf$key;
    @Unique private ChunkAccess techperf$chunk;
    @Unique private int techperf$seq;

    /**
     * @author techperf
     * @reason one-entry front cache for FULL lookups; otherwise identical to vanilla
     */
    @Overwrite
    public ChunkAccess getChunk(int x, int z, ChunkStatus status, boolean load) {
        boolean full = status == ChunkStatus.FULL && FrontChunk.ENABLED;
        if (full) {
            FrontChunk.Seq s = this.techperf$src;
            if (s != null && Thread.currentThread() == s.techperf$owner()) {
                ChunkAccess c = this.techperf$chunk;
                if (c != null && this.techperf$key == ChunkPos.pack(x, z) && this.techperf$seq == s.techperf$seq()) {
                    if (!Verify.ON) return c;
                    ChunkAccess real = ((Level) (Object) this).getChunkSource().getChunk(x, z, status, load);
                    Verify.check("chunk.front", real == c, x + "," + z);
                    this.techperf$seq = s.techperf$seq();
                    return real;
                }
            }
        }
        ChunkSource source = ((Level) (Object) this).getChunkSource();
        ChunkAccess chunk = source.getChunk(x, z, status, load);
        if (chunk == null && load) throw new IllegalStateException("Should always be able to create a chunk!");
        if (full && source instanceof FrontChunk.Seq s && Thread.currentThread() == s.techperf$owner()) {
            this.techperf$src = s;
            this.techperf$key = ChunkPos.pack(x, z);
            this.techperf$chunk = chunk;
            this.techperf$seq = s.techperf$seq();
        }
        return chunk;
    }
}
