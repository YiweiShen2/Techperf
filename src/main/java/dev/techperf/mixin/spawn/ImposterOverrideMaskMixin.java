// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.spawn.StructureOverrides;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** An imposter chunk answers structure questions from the chunk it wraps, so the mask does too. */
@Mixin(ImposterProtoChunk.class)
public abstract class ImposterOverrideMaskMixin implements StructureOverrides.Chunk {
    @Shadow @Final private LevelChunk wrapped;

    @Override
    public java.util.Map<net.minecraft.world.level.levelgen.structure.Structure, it.unimi.dsi.fastutil.longs.LongSet> techperf$rawRefs() {
        return ((StructureOverrides.Chunk) this.wrapped).techperf$rawRefs();
    }

    @Override
    public int techperf$overrideMask() {
        return ((StructureOverrides.Chunk) this.wrapped).techperf$overrideMask();
    }
}
