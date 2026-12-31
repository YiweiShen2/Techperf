// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.pathing;

import dev.techperf.util.LongObjCache;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * Level-wide cache of WalkNodeEvaluator.getPathTypeOfMob results, shared by all searches of all mobs with the same
 * PathProfile. Entries are grouped per chunk section; a section's entries are dropped as soon as any block in it or
 * in one of its 26 neighbours changes (or a chunk there loads/unloads), so a hit always equals a fresh computation.
 */
public final class SharedPathTypeCache {
    private static final int MAX_ENTRIES = 2_000_000;

    public final SectionEpochs epochs = new SectionEpochs();
    private final Long2ObjectOpenHashMap<Bucket> buckets = new Long2ObjectOpenHashMap<>();
    private long searchId;
    private int entries;

    private static final class Bucket {
        long stamp = Long.MIN_VALUE;
        long checkedSearch = -1;
        final LongObjCache<PathType[]> map = new LongObjCache<>(256);
        int size;
    }

    public long nextSearch() { return ++this.searchId; }

    private Bucket bucket(int x, int y, int z, long search, boolean create) {
        int sx = x >> 4, sy = y >> 4, sz = z >> 4;
        long key = SectionPos.asLong(sx, sy, sz);
        Bucket b = this.buckets.get(key);
        if (b == null) {
            if (!create) return null;
            b = new Bucket();
            b.stamp = this.epochs.neighbourhoodStamp(sx, sy, sz);
            b.checkedSearch = search;
            this.buckets.put(key, b);
            return b;
        }
        if (b.checkedSearch != search) {
            long now = this.epochs.neighbourhoodStamp(sx, sy, sz);
            if (now != b.stamp) {
                b.map.clear();
                this.entries -= b.size;
                b.size = 0;
                b.stamp = now;
            }
            b.checkedSearch = search;
        }
        return b;
    }

    public PathType get(int x, int y, int z, int profile, long search) {
        Bucket b = this.bucket(x, y, z, search, false);
        if (b == null) return null;
        PathType[] arr = b.map.get(packPos(x, y, z));
        return arr != null && profile < arr.length ? arr[profile] : null;
    }

    public void put(int x, int y, int z, int profile, long search, PathType type) {
        if (this.entries >= MAX_ENTRIES) {
            this.buckets.clear();
            this.entries = 0;
        }
        Bucket b = this.bucket(x, y, z, search, true);
        long pk = packPos(x, y, z);
        PathType[] arr = b.map.get(pk);
        if (arr == null || arr.length <= profile) {
            PathType[] n = new PathType[Math.max(4, Integer.highestOneBit(profile) << 1)];
            if (arr != null) System.arraycopy(arr, 0, n, 0, arr.length);
            else { b.size++; this.entries++; }
            arr = n;
            b.map.put(pk, arr);
        }
        arr[profile] = type;
    }

    private static long packPos(int x, int y, int z) {
        return net.minecraft.core.BlockPos.asLong(x, y, z);
    }
}
