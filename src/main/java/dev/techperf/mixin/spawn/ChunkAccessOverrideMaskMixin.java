// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.spawn.StructureOverrides;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChunkAccess.class)
public abstract class ChunkAccessOverrideMaskMixin implements StructureOverrides.Chunk {
    @Shadow @Final private Map<Structure, LongSet> structureReferences;
    @Unique private volatile int techperf$mask = -1;   // -1 = not computed

    @Override
    public int techperf$overrideMask() {
        int m = this.techperf$mask;
        if (m == -1) {
            m = 0;
            for (Structure s : this.structureReferences.keySet()) {
                for (var category : s.spawnOverrides().keySet()) m |= 1 << category.ordinal();
            }
            this.techperf$mask = m;
        }
        return m;
    }

    @Override public Map<Structure, LongSet> techperf$rawRefs() { return this.structureReferences; }

    @Inject(method = {"addReferenceForStructure", "setAllReferences"}, at = @At("RETURN"))
    private void techperf$refsChanged(CallbackInfo ci) {
        this.techperf$mask = -1;
    }
}
