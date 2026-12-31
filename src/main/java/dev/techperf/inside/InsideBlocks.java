// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.inside;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.debug.DebugSubscriptions;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Entity.checkInsideBlocks walks every block an entity's box passes through this tick and, for each block that is not
 * air, runs its "entity inside" effects (portals, fire, cobwebs, water, pressure plates...). For air it does nothing at
 * all. So when every block in the box around the whole path is air, the vanilla walk has no effect: this checks that
 * directly, which is much cheaper than the walk (it allocates iterators, a set and a counter per step).
 *
 * The box checked contains every block vanilla could visit: the entity's box at the start and at the end of each
 * movement, not shrunk, so it is a little bigger than vanilla's. Unloaded chunks, large boxes and the debug view of
 * block intersections all fall back to the vanilla walk. Off with -Dtechperf.noInsideBlocksFastPath.
 */
public final class InsideBlocks {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noInsideBlocksFastPath");
    /** Verify mode: set while the vanilla walk runs after this check said "all air", so any block effect is a mismatch. */
    public static final ThreadLocal<Boolean> EXPECT_NONE = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final int MAX_BLOCKS = 64;

    private InsideBlocks() {}

    public static boolean allAir(ServerLevel level, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return allAir(level, minX, minY, minZ, maxX, maxY, maxZ, false);
    }

    /** With {@code water}, plain water blocks (not waterlogged blocks, not bubble columns) count as air too. */
    public static boolean allAir(ServerLevel level, boolean water, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        return allAir(level, minX, minY, minZ, maxX, maxY, maxZ, water);
    }

    private static boolean allAir(ServerLevel level, double minX, double minY, double minZ, double maxX, double maxY, double maxZ, boolean water) {
        int x0 = Mth.floor(minX), y0 = Mth.floor(minY), z0 = Mth.floor(minZ);
        int x1 = Mth.floor(maxX), y1 = Mth.floor(maxY), z1 = Mth.floor(maxZ);
        long vol = (long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        if (vol > MAX_BLOCKS) return false;
        if (level.getServer().debugSubscribers().hasAnySubscriberFor(DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS)) return false;
        int wMinY = level.getMinY(), maxYW = level.getMaxY();
        var cache = level.getChunkSource();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            LevelChunk c = cache.getChunkNow(cx, cz);
            if (c == null) return false;
            LevelChunkSection[] secs = c.getSections();
            int ya = Math.max(y0, wMinY), yb = Math.min(y1, maxYW);   // outside the world is void air
            for (int sy = ya >> 4; sy <= yb >> 4; sy++) {
                LevelChunkSection s = secs[c.getSectionIndexFromSectionY(sy)];
                if (s.hasOnlyAir()) continue;
                for (int x = Math.max(x0, cx << 4), xe = Math.min(x1, (cx << 4) + 15); x <= xe; x++)
                    for (int y = Math.max(ya, sy << 4), ye = Math.min(yb, (sy << 4) + 15); y <= ye; y++)
                        for (int z = Math.max(z0, cz << 4), ze = Math.min(z1, (cz << 4) + 15); z <= ze; z++)
                            { net.minecraft.world.level.block.state.BlockState st = s.getBlockState(x & 15, y & 15, z & 15);
                                if (!st.isAir() && !(water && st.getBlock() == net.minecraft.world.level.block.Blocks.WATER)) return false; }
            }
        }
        return true;
    }
}
