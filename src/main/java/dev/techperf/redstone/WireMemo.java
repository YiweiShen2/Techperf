// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.redstone;

import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * How strongly blocks other than dust power each dust, remembered while one cascade of block updates runs. A dust line
 * that turns off steps down one power level at a time and asks this many times per dust.
 *
 * The answer reads only the blocks around the dust, and dust itself gives no power while it is worked out. So it holds
 * until a block changes in this level, except dust that stays dust (its power or shape). Some power sources keep their
 * strength outside the block state (comparators, trapped chests); those change between cascades, never inside one, so
 * nothing is kept from one cascade to the next. With blocks from other mods in the game it stays off.
 */
public final class WireMemo {
    public static final boolean ON = !Boolean.getBoolean("techperf.noWireMemo");
    public static long hits, misses;

    public interface Holder { WireMemo techperf$wireMemo(); }
    public interface Cascade { boolean techperf$running(); }

    private static final int SIZE = 512;
    private final long[] keys = new long[SIZE], stamps = new long[SIZE];
    private final byte[] power = new byte[SIZE];
    private long epoch = 1;
    private static Boolean vanillaBlocks;

    private Cascade cascade;

    /** A cascade starts. */
    public void next(Cascade c) { epoch++; cascade = c; }

    /** Whether a cascade is running in this level right now. */
    public boolean running() { return cascade != null && cascade.techperf$running(); }

    public void blockChanged(BlockState old, BlockState now) {
        if (!(old.is(Blocks.REDSTONE_WIRE) && now.is(Blocks.REDSTONE_WIRE))) epoch++;
    }

    public static boolean usable() {
        Boolean v = vanillaBlocks;
        if (v == null) {
            boolean all = true;
            for (var id : BuiltInRegistries.BLOCK.keySet()) if (!id.getNamespace().equals("minecraft")) { all = false; break; }
            vanillaBlocks = v = all;
        }
        return v;
    }

    private static int slot(long key) { return (int) ((key * 0x9E3779B97F4A7C15L) >>> 55); }

    /** The remembered strength, or -1. */
    public int get(long key) {
        int s = slot(key);
        if (keys[s] == key && stamps[s] == epoch) { hits++; return power[s]; }
        return -1;
    }

    public void put(long key, int p) {
        int s = slot(key);
        keys[s] = key; stamps[s] = epoch; power[s] = (byte) p; misses++;
    }

    public static void check(Level level, BlockPos pos, int remembered, int real) {
        Verify.check("redstone.wireMemo", remembered == real, pos + " " + remembered + " vs " + real);
    }
}
