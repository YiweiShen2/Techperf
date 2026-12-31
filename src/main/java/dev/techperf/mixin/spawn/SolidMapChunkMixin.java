// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.spawn.SolidMap;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(LevelChunk.class)
public abstract class SolidMapChunkMixin implements SolidMap.ChunkHolder {
    @Unique private SolidMap techperf$solidMap;
    @Override public SolidMap techperf$solidMap() { return techperf$solidMap; }
    @Override public void techperf$setSolidMap(SolidMap m) { techperf$solidMap = m; }
}
