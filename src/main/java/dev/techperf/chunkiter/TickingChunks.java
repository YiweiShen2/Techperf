// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.chunkiter;

import java.util.concurrent.atomic.AtomicInteger;

/**
 * ChunkMap.forEachBlockTickingChunk walks the simulation-distance map every tick, looks each position up in the chunk
 * map and asks its holder for the ticking chunk. The answer only changes when the simulation map changes, the chunk
 * map is swapped, a holder's ticking-chunk future is replaced, or a pending one completes. The resulting list of chunks,
 * in the very same order, is kept until one of those happens.
 */
public final class TickingChunks {
    private TickingChunks() {}

    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noTickingChunkCache");

    /** Bumped whenever any ChunkHolder's ticking-chunk future is replaced (any level, any thread). */
    public static final AtomicInteger HOLDER_FUTURES = new AtomicInteger();

    public interface Tracker { int techperf$mods(); }
    public interface DistanceManagerAccess { Object techperf$simulationTracker(); }
}
