// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.spawn;

import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * One bit per block saying "certainly a redstone conductor". Natural spawning starts each attempt at a random block and
 * gives up at once if it is one, which is the usual outcome underground. Finding that out from the section means
 * following a chain of objects that are rarely in the CPU cache; the bits need a single read.
 *
 * A set bit is only given to vanilla blocks whose shape never depends on their surroundings, so it can't be wrong. A
 * clear bit means "ask the block itself". Bits are built for a section after it has been picked many times (so nothing
 * is built for chunks players only pass through) and are updated on every block change.
 */
public final class SolidMap {
    public static final boolean ON = !Boolean.getBoolean("techperf.noSolidMap");
    private static final int BUILD_AFTER = Integer.getInteger("techperf.solidMapAfter", 200);
    public static long hits, asks, builds;

    public interface ChunkHolder { SolidMap techperf$solidMap(); void techperf$setSolidMap(SolidMap m); }
    public interface SectionHolder { void techperf$solidOwner(SolidMap map, int index); }

    private final long[] bits;                    // 64 longs per section
    private final LevelChunkSection[] built;      // the section object the bits describe, or null
    private final short[] picks;
    private final int minY;

    private SolidMap(LevelChunk chunk) {
        int n = chunk.getSections().length;
        bits = new long[n * 64]; built = new LevelChunkSection[n]; picks = new short[n]; minY = chunk.getMinY();
    }

    public static boolean surelySolid(LevelChunk chunk, BlockPos pos) {
        ChunkHolder h = (ChunkHolder) chunk;
        SolidMap m = h.techperf$solidMap();
        if (m == null) h.techperf$setSolidMap(m = new SolidMap(chunk));
        int y = pos.getY() - m.minY, s = y >> 4;
        if (y < 0 || s >= m.built.length) return false;
        if (m.built[s] == null) {
            if (++m.picks[s] < BUILD_AFTER) { asks++; return false; }
            m.build(chunk.getSections()[s], s);
        }
        boolean solid = (m.bits[(s << 6) + ((y & 15) << 2) + ((pos.getZ() & 15) >> 2)] >>> (((pos.getZ() & 3) << 4) + (pos.getX() & 15)) & 1L) != 0;
        if (solid) hits++; else asks++;
        if (Verify.ON) {
            Verify.check("spawn.solidMapSection", m.built[s] == chunk.getSections()[s], pos);
            BlockState real = chunk.getBlockState(pos);
            Verify.check("spawn.solidMap", solid == certain(real) && (!solid || real.isRedstoneConductor(chunk, pos)), pos + " " + real);
        }
        return solid;
    }

    private void build(LevelChunkSection sec, int s) {
        builds++;
        java.util.Arrays.fill(bits, s << 6, (s + 1) << 6, 0L);
        if (!sec.hasOnlyAir()) {
            BlockState last = null; boolean lastSolid = false;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                BlockState st = sec.getBlockState(x, y, z);
                if (st != last) { last = st; lastSolid = certain(st); }
                if (lastSolid) bits[(s << 6) + (y << 2) + (z >> 2)] |= 1L << ((z & 3) << 4) + x;
            }
        }
        built[s] = sec;
        ((SectionHolder) sec).techperf$solidOwner(this, s);
    }

    public void changed(LevelChunkSection sec, int s, int x, int y, int z, BlockState now) {
        if (built[s] != sec) return;
        int i = (s << 6) + (y << 2) + (z >> 2); long b = 1L << ((z & 3) << 4) + x;
        if (certain(now)) bits[i] |= b; else bits[i] &= ~b;
    }

    /** The section's contents were replaced wholesale: rebuild on the next pick. */
    public void forget(LevelChunkSection sec, int s) { if (built[s] == sec) built[s] = null; }

    static boolean certain(BlockState st) {
        byte f = ((StateFlag) st).techperf$solidFlag();
        if (f == 0) ((StateFlag) st).techperf$setSolidFlag(f = compute(st) ? (byte) 1 : (byte) 2);
        return f == 1;
    }

    private static boolean compute(BlockState st) {
        return !st.getBlock().hasDynamicShape()
                && BuiltInRegistries.BLOCK.getKey(st.getBlock()).getNamespace().equals("minecraft")
                && st.isRedstoneConductor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    public interface StateFlag { byte techperf$solidFlag(); void techperf$setSolidFlag(byte f); }
}
