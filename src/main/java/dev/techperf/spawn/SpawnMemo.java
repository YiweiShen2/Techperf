// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.spawn;

import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.biome.MobSpawnSettings;

/**
 * Natural spawning asks "which mobs can spawn here?" twice for the first spot of every group: once to pick the mob,
 * and again, a moment later and at the same spot, to confirm the mob it just picked. Nothing in the world changes
 * between the two questions, so the second one reuses the first answer. The answer is kept for exactly one use, per
 * dimension, and only for the call that immediately follows.
 */
public final class SpawnMemo {
    public static final boolean ON = !Boolean.getBoolean("techperf.noSpawnMemo");
    public static final boolean BIOME_SKIP = !Boolean.getBoolean("techperf.noSpawnBiomeSkip");

    public static final boolean DISTANCE_FIRST = !Boolean.getBoolean("techperf.noDistanceFirst");

    public interface Holder { SpawnMemo techperf$spawnMemo(); }

    public boolean set;
    public MobCategory category;
    public long pos;
    public WeightedList<MobSpawnSettings.SpawnerData> list;
    public long hits, misses;

    /** Mob types that some biome of this dimension gives a spawn cost, or null when that can't be told (see SpawnCosts). */
    public java.util.Set<net.minecraft.world.entity.EntityType<?>> costly;
    public Object costlyOf;
}
