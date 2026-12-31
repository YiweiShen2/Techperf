// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.pathing;

import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.pathfinder.PathType;

/**
 * Everything (besides the world) that WalkNodeEvaluator.getPathTypeOfMob depends on:
 * mob footprint in blocks, door flags and the malus of every path type. Interned to a small id.
 */
public final class PathProfile {
    /** Block path types shared between searches. Off: -Dtechperf.noPathCache=true. */
    public static final boolean SHARED = !Boolean.getBoolean("techperf.noPathCache");
    /** Whole paths of a mob that asks again for the same one. Off: -Dtechperf.noPathMemo=true. */
    public static final boolean MEMO = !Boolean.getBoolean("techperf.noPathMemo");
    private static final PathType[] TYPES = PathType.values();
    private static final ConcurrentHashMap<Key, Integer> IDS = new ConcurrentHashMap<>();
    public static final int MAX_PROFILES = 256;

    private record Key(int w, int h, int d, boolean passDoors, boolean openDoors, int[] malusBits) {
        @Override public boolean equals(Object o) {
            return o instanceof Key k && k.w == w && k.h == h && k.d == d && k.passDoors == passDoors
                && k.openDoors == openDoors && Arrays.equals(k.malusBits, malusBits);
        }
        @Override public int hashCode() {
            return ((w * 31 + h) * 31 + d) * 31 + (passDoors ? 1 : 0) + (openDoors ? 2 : 0) + Arrays.hashCode(malusBits) * 7;
        }
    }

    /** @return profile id, or -1 when this mob should not use the shared cache. */
    public static int of(Mob mob, int w, int h, int d, boolean passDoors, boolean openDoors) {
        if (w > 8 || h > 8 || d > 8) return -1;
        int[] bits = new int[TYPES.length];
        for (int i = 0; i < TYPES.length; i++) bits[i] = Float.floatToIntBits(mob.getPathfindingMalus(TYPES[i]));
        Key k = new Key(w, h, d, passDoors, openDoors, bits);
        Integer id = IDS.get(k);
        if (id == null) {
            synchronized (IDS) {
                id = IDS.get(k);
                if (id == null) {
                    if (IDS.size() >= MAX_PROFILES) return -1;
                    id = IDS.size();
                    IDS.put(k, id);
                }
            }
        }
        return id;
    }
}
