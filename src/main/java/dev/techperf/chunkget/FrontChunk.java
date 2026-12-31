// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.chunkget;

import net.fabricmc.loader.api.FabricLoader;

/**
 * One-entry chunk cache in front of ServerChunkCache.getChunk, for FULL-status lookups (every block read goes through one).
 *
 * Exactness: the entry is used only if the last call into ServerChunkCache.getChunk on its owner thread was for this
 * same chunk and FULL status, returned a chunk, and no clearCache happened since. Each such call bumps a counter, so
 * "the counter has not moved" proves it. In that state the chunk cache (vanilla's or Lithium's) holds exactly this
 * chunk for this key and would return it from its cache with no side effects, so skipping the call changes nothing.
 * Turned off with -Dtechperf.noFrontChunkCache, and automatically when a mod that replaces the chunk system is loaded.
 */
public final class FrontChunk {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noFrontChunkCache")
            && !FabricLoader.getInstance().isModLoaded("c2me")
            && !FabricLoader.getInstance().isModLoaded("moonrise");

    /** Implemented by ServerChunkCache. */
    public interface Seq {
        int techperf$seq();
        Thread techperf$owner();
    }
}
