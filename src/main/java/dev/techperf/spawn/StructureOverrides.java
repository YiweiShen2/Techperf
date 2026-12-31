// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.spawn;

/**
 * Natural spawning asks, for every spawn attempt, whether any structure referenced by the chunk overrides the mob list for
 * this mob category (fortress monsters, ocean monument guardians, ...). Vanilla walks the chunk's whole structure map
 * each time. Each chunk now remembers one bit per category saying whether any of its structures has such an override.
 * When the bit is 0 the vanilla loop would find nothing, so it is skipped and the biome's list is used, as in vanilla.
 * The bits are recomputed after the chunk's structure references change. Off with -Dtechperf.noStructureMask.
 */
public final class StructureOverrides {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noStructureMask");

    public interface Chunk {
        /** Bit i set = some referenced structure overrides spawns for MobCategory ordinal i. */
        int techperf$overrideMask();
        /** The chunk's own reference map (not the read-only view getAllReferences returns). */
        java.util.Map<net.minecraft.world.level.levelgen.structure.Structure, it.unimi.dsi.fastutil.longs.LongSet> techperf$rawRefs();
    }
}
