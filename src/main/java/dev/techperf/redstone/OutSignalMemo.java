// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.redstone;

import dev.techperf.util.Verify;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/**
 * BlockEntity.setChanged → Level.updateNeighbourForOutputSignal(pos) only ever updates a comparator at one of 8 spots:
 * the 4 side neighbours, or 2 blocks out behind a redstone conductor. With no comparator at any of those spots it
 * only reads blocks. That answer is remembered per position and reused until a comparator is placed or removed
 * anywhere, or any chunk loads or unloads. The scan itself only reads loaded chunks; if one of the 8 spots is in a chunk
 * that isn't loaded, the original method runs (vanilla can load a chunk there).
 */
public final class OutSignalMemo {
    private OutSignalMemo() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noSetChangedFast");
    public static long skips, scans;

    private static int epoch = 1;
    private static final VarHandle EP;
    static {
        try { EP = MethodHandles.lookup().findStaticVarHandle(OutSignalMemo.class, "epoch", int.class); }
        catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }
    public static void bump() { EP.setOpaque((int) EP.getOpaque() + 1); }
    private static int epoch() { return (int) EP.getOpaque(); }

    private static final int SIZE = 4096, MASK = SIZE - 1;
    private static final ThreadLocal<Object[]> LEVELS = ThreadLocal.withInitial(() -> new Object[SIZE]);
    private static final ThreadLocal<long[]> POS = ThreadLocal.withInitial(() -> new long[SIZE]);
    private static final ThreadLocal<int[]> EPOCH = ThreadLocal.withInitial(() -> new int[SIZE]);

    /** True if the update may be skipped (no comparator at any of the 8 spots). */
    public static boolean noComparator(Level level, BlockPos pos) {
        if (!ENABLED || level.isClientSide()) return false;
        long p = pos.asLong();
        int i = (int) ((p * 0x9E3779B97F4A7C15L) >>> 52) & MASK;
        Object[] lv = LEVELS.get(); long[] ps = POS.get(); int[] ep = EPOCH.get();
        int e = epoch();
        boolean[] nc = NONE.get();
        if (lv[i] == level && ps[i] == p && ep[i] == e) {
            if (!nc[i]) return false;                  // a comparator is near: run the original, no scan of ours
            if (Verify.ON) Verify.check("redstone.outSignalSkip", scan(level, pos) == 1, pos);
            skips++;
            return true;
        }
        scans++;
        int r = scan(level, pos);
        if (r == 0) return false;                      // a chunk isn't loaded: don't remember anything
        lv[i] = level; ps[i] = p; ep[i] = e; nc[i] = r == 1;
        return r == 1;
    }

    private static final ThreadLocal<boolean[]> NONE = ThreadLocal.withInitial(() -> new boolean[SIZE]);

    /** 1: no comparator at the 8 spots; 2: a comparator is there; 0: one of the spots is in a chunk that isn't loaded. */
    private static int scan(Level level, BlockPos pos) {
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = 1;
        for (Direction d : Direction.Plane.HORIZONTAL) {
            m.setWithOffset(pos, d);
            if (!level.hasChunkAt(m)) return 0;
            if (level.getBlockState(m).is(Blocks.COMPARATOR)) r = 2;
            m.move(d);
            if (!level.hasChunkAt(m)) return 0;
            if (level.getBlockState(m).is(Blocks.COMPARATOR)) r = 2;
        }
        return r;
    }
}
