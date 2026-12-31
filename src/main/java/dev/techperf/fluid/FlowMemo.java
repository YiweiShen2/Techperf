// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.fluid;

import dev.techperf.collide.SectionVersion;
import dev.techperf.util.Verify;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

/**
 * Entity fluid pushing asks, for every fluid block an entity touches, FluidState.getHeight(level, pos) and
 * FluidState.getFlow(level, pos). Both read only fluid and block states in the 3x3x3 cube around pos (getFlow: the 4
 * side neighbours, the blocks under and above them; getHeight: the block above). Items in a water stream ask the same
 * position again and again. The answers are remembered per position and reused while the fluid state at pos is the same
 * object, the chunks holding the cube are still loaded, and no block was set in any section of the cube.
 */
public final class FlowMemo {
    private FlowMemo() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noFlowCache");
    public static long hits, misses;

    private static final int SIZE = 2048, MASK = SIZE - 1;

    static final class Entry {
        long pos; Level level; FluidState fluid;
        Vec3 flow; float height; boolean hasFlow, hasHeight;
        final LevelChunk[] chunks = new LevelChunk[4]; int nc;
        final LevelChunkSection[] secs = new LevelChunkSection[8]; final int[] vers = new int[8]; int ns;
        boolean valid;
    }

    private static final ThreadLocal<Entry[]> TABLE = ThreadLocal.withInitial(() -> {
        Entry[] t = new Entry[SIZE];
        for (int i = 0; i < SIZE; i++) t[i] = new Entry();
        return t;
    });

    private static int slot(long p) {
        long h = p * 0x9E3779B97F4A7C15L;
        return (int) (h >>> 40) & MASK;
    }

    /** The entry for pos, refreshed if stale; null if this position can't be cached. */
    private static Entry entry(ServerLevel level, BlockPos pos, FluidState fs) {
        long p = pos.asLong();
        Entry e = TABLE.get()[slot(p)];
        if (e.valid && e.pos == p && e.level == level && e.fluid == fs && fresh(e)) return e;
        if (!track(e, level, pos)) { e.valid = false; return null; }
        e.pos = p; e.level = level; e.fluid = fs; e.hasFlow = false; e.hasHeight = false; e.valid = true;
        return e;
    }

    private static boolean fresh(Entry e) {
        for (int i = 0; i < e.nc; i++)
            if (!((dev.techperf.mixin.collide.LevelChunkLoadedAccess) e.chunks[i]).techperf$loaded()) return false;
        for (int i = 0; i < e.ns; i++)
            if (((SectionVersion) e.secs[i]).techperf$version() != e.vers[i]) return false;
        return true;
    }

    private static boolean track(Entry e, ServerLevel level, BlockPos pos) {
        int x = pos.getX(), y = pos.getY(), z = pos.getZ();
        int cx0 = (x - 1) >> 4, cx1 = (x + 1) >> 4, cz0 = (z - 1) >> 4, cz1 = (z + 1) >> 4;
        int sy0 = Math.max((y - 1) >> 4, level.getMinSectionY()), sy1 = Math.min((y + 1) >> 4, level.getMaxSectionY());
        e.nc = 0; e.ns = 0;
        for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
            LevelChunk c = level.getChunkSource().getChunkNow(cx, cz);
            if (c == null) return false;
            e.chunks[e.nc++] = c;
            for (int sy = sy0; sy <= sy1; sy++) {
                LevelChunkSection s = c.getSection(level.getSectionIndexFromSectionY(sy));
                e.secs[e.ns] = s; e.vers[e.ns] = ((SectionVersion) s).techperf$version(); e.ns++;
            }
        }
        return true;
    }

    public static Vec3 flow(Level level, BlockPos pos, FluidState fs, Supplier<Vec3> original) {
        if (!ENABLED || !(level instanceof ServerLevel sl)) return original.get();
        Entry e = entry(sl, pos, fs);
        if (e == null) return original.get();
        if (e.hasFlow) {
            if (Verify.ON) {
                Vec3 r = original.get();
                Verify.check("fluid.flowMemo", r.x == e.flow.x && r.y == e.flow.y && r.z == e.flow.z, pos + " memo=" + e.flow + " real=" + r);
                return r;
            }
            hits++;
            return e.flow;
        }
        Vec3 r = original.get();
        e.flow = r; e.hasFlow = true; misses++;
        return r;
    }

    public static float height(Level level, BlockPos pos, FluidState fs, Supplier<Float> original) {
        if (!ENABLED || !(level instanceof ServerLevel sl)) return original.get();
        Entry e = entry(sl, pos, fs);
        if (e == null) return original.get();
        if (e.hasHeight) {
            if (Verify.ON) {
                float r = original.get();
                Verify.check("fluid.heightMemo", Float.floatToRawIntBits(r) == Float.floatToRawIntBits(e.height), pos + " memo=" + e.height + " real=" + r);
                return r;
            }
            hits++;
            return e.height;
        }
        float r = original.get();
        e.height = r; e.hasHeight = true; misses++;
        return r;
    }
}
