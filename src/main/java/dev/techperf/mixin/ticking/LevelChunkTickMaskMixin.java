// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ticking;

import dev.techperf.ticking.TickMask;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelChunk.class)
public abstract class LevelChunkTickMaskMixin implements TickMask.ChunkHolder {
    @Unique private long techperf$mask;
    @Unique private boolean techperf$dirty = true;
    @Unique private LevelChunkSection[] techperf$snap;
    @Override public long techperf$mask() { return techperf$mask; }
    @Override public void techperf$setMask(long m) { techperf$mask = m; }
    @Override public boolean techperf$dirty() { return techperf$dirty; }
    @Override public void techperf$setDirty(boolean d) { techperf$dirty = d; }
    @Override public LevelChunkSection[] techperf$snap() { return techperf$snap; }
    @Override public void techperf$setSnap(LevelChunkSection[] s) { techperf$snap = s; }
}
