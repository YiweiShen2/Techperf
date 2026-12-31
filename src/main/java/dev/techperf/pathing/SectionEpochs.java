// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.pathing;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.SectionPos;

/** Per-level modification counters for chunk sections. Counters only ever grow. */
public final class SectionEpochs {
    private final Long2LongOpenHashMap counters = new Long2LongOpenHashMap();
    private final Long2LongOpenHashMap columns = new Long2LongOpenHashMap();

    public void bump(int sx, int sy, int sz) {
        this.counters.addTo(SectionPos.asLong(sx, sy, sz), 1L);
        this.columns.addTo(net.minecraft.world.level.ChunkPos.pack(sx, sz), 1L);
    }

    public long get(long sectionKey) {
        return this.counters.get(sectionKey);
    }

    /** Sum of the column counters over a chunk rectangle (inclusive). */
    public long columnStamp(int cx0, int cz0, int cx1, int cz1) {
        if (this.columns.isEmpty()) return 0L;
        long s = 0;
        for (int x = cx0; x <= cx1; x++)
            for (int z = cz0; z <= cz1; z++)
                s += this.columns.get(net.minecraft.world.level.ChunkPos.pack(x, z));
        return s;
    }

    /** Sum of the counters of a section and its 26 neighbours. Changes whenever any of them changes. */
    public long neighbourhoodStamp(int sx, int sy, int sz) {
        if (this.counters.isEmpty()) return 0L;
        long s = 0;
        for (int dx = -1; dx <= 1; dx++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dz = -1; dz <= 1; dz++)
                    s += this.counters.get(SectionPos.asLong(sx + dx, sy + dy, sz + dz));
        return s;
    }
}
