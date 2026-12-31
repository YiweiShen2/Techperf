// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.shulker;

import dev.techperf.pathing.LevelPathCacheHolder;
import dev.techperf.pathing.SectionEpochs;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Shulkers that can't attach test the same few thousand spots over and over: up to seven collision boxes and six faces
 * per spot. This remembers, per spot, which faces the blocks allow and whether the spot itself is free of blocks, so one
 * lookup replaces all block tests. Entities and the world border are still tested every time, and the random draws that
 * pick the spots are untouched.
 *
 * Scaffolding is solid only for entities above it, so the entity's height is part of the key, reduced to the number of
 * block tops around the spot that it stands above (the only thing scaffolding asks, with the same comparison).
 *
 * An entry is used only while no block near the spot changed in a way these tests can see and no chunk there loaded or
 * unloaded, and only when every block there has a shape that depends on nothing but its state and position. Changes are
 * counted per 4x4x4 cell, so redstone running next to a farm does not make its shulkers forget every spot.
 */
public final class AttachSpots {
    public static final boolean ON = !Boolean.getBoolean("techperf.noAttachSpots");
    private static final int SIZE = 1 << 17, MASK = SIZE - 1, R = 2;
    /** Verdict bits: one per face (Direction ordinal), then the spot's own box. */
    public static final int BOX_FREE = 1 << 6, UNKNOWN = -1;
    private static final int CACHED = 1 << 7, USABLE = 1 << 8, ABOVE = 9, SHIFT = 12;
    public static long hits, misses;

    /** Two longs per slot: packed position, then stamp and verdict. */
    private final long[] table = new long[SIZE * 2];

    public interface Holder {
        AttachSpots techperf$attachSpots();
        /** The same, or null while no shulker here has asked for a spot yet. */
        AttachSpots techperf$attachSpotsIfUsed();
    }
    /** The block-only part of vanilla's tests for this shulker (implemented by the Shulker mixin). */
    public interface Probe { int techperf$blockVerdict(BlockPos spot); }

    /** What the blocks allow at this spot, or UNKNOWN when it can't be remembered. */
    public static int verdict(ServerLevel level, Shulker shulker, BlockPos spot) {
        if (!ON || shulker.getScale() != 1.0F || shulker.isDescending()) return UNKNOWN;
        long[] t = ((Holder) level).techperf$attachSpots().table;
        int x = spot.getX(), y = spot.getY(), z = spot.getZ();
        long key = spot.asLong(), stamp = stamp(level, x, y, z);
        int above = 0;
        for (double ey = shulker.getY(); above < 6 && ey > (double) (y - R + above) - 1.0E-5F; ) above++;   // tops from y-2 to y+3
        int o = ((int) ((key * 0x9E3779B97F4A7C15L + above * 0xC2B2AE3D27D4EB4FL) >>> 40) & MASK) << 1;
        long v = t[o + 1];
        if (t[o] == key && (v & CACHED) != 0 && (v >>> ABOVE & 7) == above && v >>> SHIFT == stamp) {
            hits++;
            return (v & USABLE) != 0 ? (int) v & 127 : UNKNOWN;
        }
        misses++;
        boolean usable = BlockFreeCache.cacheable(level, x - R, y - R, z - R, x + R, y + R, z + R);
        int verdict = usable ? ((Probe) shulker).techperf$blockVerdict(spot) : 0;
        t[o] = key;
        t[o + 1] = stamp << SHIFT | (long) above << ABOVE | CACHED | (usable ? USABLE : 0) | verdict;
        return usable ? verdict : UNKNOWN;
    }

    public static final boolean FINE = !Boolean.getBoolean("techperf.noAttachCells");
    /** Block changes that matter, per 4x4x4 cell, and loads and unloads, per chunk. Counters only grow. */
    private final Long2LongOpenHashMap cells = new Long2LongOpenHashMap(), chunkLoads = new Long2LongOpenHashMap();

    /** A block of this level changed. Called by the thread that ticks the level. */
    public void blockChanged(BlockPos pos, BlockState before, BlockState after) {
        if (FINE && !sameForAttaching(pos, before, after)) cells.addTo(BlockPos.asLong(pos.getX() >> 2, pos.getY() >> 2, pos.getZ() >> 2), 1L);
    }

    public void chunkLoadChanged(int cx, int cz) { if (FINE) chunkLoads.addTo(ChunkPos.pack(cx, cz), 1L); }

    /**
     * The tests look at whether a block is air or a moving piston, at its class, and at its collision shape. Two states
     * of one block with the same shape (an observer or lever switching, for example) give the same answers.
     */
    private static boolean sameForAttaching(BlockPos pos, BlockState before, BlockState after) {
        if (before == after) return true;
        if (before.getBlock() != after.getBlock()) return false;
        Class<?> c = before.getBlock().getClass();
        return c != ScaffoldingBlock.class && c != LiquidBlock.class && BlockFreeCache.pureShape(c)
                && before.isAir() == after.isAir()
                && before.getCollisionShape(EmptyBlockGetter.INSTANCE, pos) == after.getCollisionShape(EmptyBlockGetter.INSTANCE, pos);
    }

    private long fineStamp(int x, int y, int z) {
        long s = 0;
        for (int cx = x - R >> 2; cx <= x + R >> 2; cx++)
            for (int cy = y - R >> 2; cy <= y + R >> 2; cy++)
                for (int cz = z - R >> 2; cz <= z + R >> 2; cz++) s += cells.get(BlockPos.asLong(cx, cy, cz));
        for (int cx = x - R >> 4; cx <= x + R >> 4; cx++)
            for (int cz = z - R >> 4; cz <= z + R >> 4; cz++) s += chunkLoads.get(ChunkPos.pack(cx, cz));
        return s;
    }

    private static long stamp(ServerLevel level, int x, int y, int z) {
        if (FINE) return ((Holder) level).techperf$attachSpots().fineStamp(x, y, z);
        SectionEpochs ep = ((LevelPathCacheHolder) level).techperf$pathCache().epochs;
        long s = 0;   // counters only grow, so any change moves the sum
        for (int sx = x - R >> 4; sx <= x + R >> 4; sx++)
            for (int sy = y - R >> 4; sy <= y + R >> 4; sy++)
                for (int sz = z - R >> 4; sz <= z + R >> 4; sz++) s += ep.get(SectionPos.asLong(sx, sy, sz));
        return s;
    }
}
