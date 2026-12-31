// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * For one chunk section: which blocks have no collision at all, which are plain full cubes, and which need care (taller
 * than a block, or a shape that depends on more than the state: fences, moving pistons, scaffolding, modded blocks).
 * Kept up to date on every block change. An entity that moves through free blocks and full cubes only (a glass or stone
 * killing chamber, a drop falling on a floor) gets its collision answer from these bits, with vanilla's axis order,
 * tolerances and step-up rule; in any other surroundings the normal calculation runs. Also remembers which blocks do
 * nothing to an entity inside them, for {@link #allInert}.
 */
public final class FreeSpace {
    public static final boolean ON = !Boolean.getBoolean("techperf.noFreeSpace");
    /** Questions a section must see before its bits are built. */
    private static final int WARMUP = 32;
    public static long fast, slow;

    public interface Holder {
        FreeSpace techperf$freeSpace();
        void techperf$setFreeSpace(FreeSpace f);
        int techperf$freeSpaceAsked();
    }

    /** One 16-bit row along x per (y << 4 | z). */
    private final short[] free = new short[256], full = new short[256], care = new short[256], inert = new short[256];
    private int careCount;

    private static int kind(BlockState s) {
        if (s.isAir()) return 0;
        if (!CollideCache.staticShape(s, false, false) || s.hasLargeCollisionShape()) return 2;
        VoxelShape c = s.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        return c.isEmpty() ? 0 : c == Shapes.block() ? 1 : 3;
    }

    private FreeSpace(LevelChunkSection s) {
        for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
            BlockState b = s.getBlockState(x, y, z);
            put(x, y, z, kind(b));
            if (InertBlocks.inert(b)) inert[y << 4 | z] |= (short) (1 << x);
        }
    }

    private void put(int x, int y, int z, int kind) {
        int row = y << 4 | z;
        short bit = (short) (1 << x);
        if (kind == 0) free[row] |= bit; else if (kind == 1) full[row] |= bit; else if (kind == 2) { care[row] |= bit; careCount++; }
    }

    public void changed(int x, int y, int z, BlockState now) {
        int row = y << 4 | z, bit = 1 << x;
        if ((care[row] & bit) != 0) careCount--;
        free[row] &= (short) ~bit; full[row] &= (short) ~bit; care[row] &= (short) ~bit;
        put(x, y, z, kind(now));
        if (InertBlocks.inert(now)) inert[row] |= (short) bit; else inert[row] &= (short) ~bit;
    }

    private static final int NO = 0, FREE = 1, CUBES = 2;
    private static final int MAX_BLOCKS = 100;

    /** The full cubes found by the last {@link #look}, one bit row along x per (y - y0) * nz + (z - z0). */
    private static final class Scratch { final int[] rows = new int[MAX_BLOCKS]; int x0, y0, z0, ny, nz; }
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    /**
     * Looks at the blocks from (x0, y0, z0) to (x1, y1, z1). FREE: none of them has a collision shape. CUBES: they are
     * free or plain full cubes, listed in {@code out}. NO: anything else, or a block that needs care in or next to them.
     */
    private static int look(ServerLevel level, Scratch out, int x0, int y0, int z0, int x1, int y1, int z1) {
        int ny = y1 - y0 + 1, nz = z1 - z0 + 1;
        if ((long) (x1 - x0 + 1) * ny * nz > MAX_BLOCKS) return NO;
        int[] rows = out.rows;
        java.util.Arrays.fill(rows, 0, ny * nz, 0);
        out.x0 = x0; out.y0 = y0; out.z0 = z0; out.ny = ny; out.nz = nz;
        int result = FREE;
        for (int cx = x0 - 1 >> 4; cx <= x1 + 1 >> 4; cx++) for (int cz = z0 - 1 >> 4; cz <= z1 + 1 >> 4; cz++) {
            if (!(level.getChunkForCollisions(cx, cz) instanceof LevelChunk chunk)) return NO;
            int bx = cx << 4, bz = cz << 4;
            for (int sy = y0 - 1 >> 4; sy <= y1 + 1 >> 4; sy++) {
                if (sy < level.getMinSectionY() || sy > level.getMaxSectionY()) return NO;
                LevelChunkSection s = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (s.hasOnlyAir()) continue;
                FreeSpace f = of(s);
                if (f == null) return NO;
                int by = sy << 4;
                if (f.careCount != 0) {
                    int mask = mask(x0 - 1 - bx, x1 + 1 - bx);
                    for (int y = Math.max(y0 - 1 - by, 0), ye = Math.min(y1 + 1 - by, 15); y <= ye; y++)
                        for (int z = Math.max(z0 - 1 - bz, 0), ze = Math.min(z1 + 1 - bz, 15); z <= ze; z++)
                            if ((f.care[y << 4 | z] & mask) != 0) return NO;
                }
                int mask = mask(x0 - bx, x1 - bx);
                if (mask == 0) continue;
                for (int y = Math.max(y0 - by, 0), ye = Math.min(y1 - by, 15); y <= ye; y++)
                    for (int z = Math.max(z0 - bz, 0), ze = Math.min(z1 - bz, 15); z <= ze; z++) {
                        int row = y << 4 | z;
                        if ((f.free[row] & mask) == mask) continue;
                        if (((f.free[row] | f.full[row]) & mask) != mask) return NO;
                        int bits = f.full[row] & mask;
                        rows[(by + y - y0) * nz + bz + z - z0] |= bx >= x0 ? bits << bx - x0 : bits >>> x0 - bx;
                        result = CUBES;
                    }
            }
        }
        return result;
    }

    /** This section's bits, built once it was asked often enough; null until then. */
    private static FreeSpace of(LevelChunkSection s) {
        Holder h = (Holder) s;
        FreeSpace f = h.techperf$freeSpace();
        if (f == null) {
            if (h.techperf$freeSpaceAsked() < WARMUP) return null;
            h.techperf$setFreeSpace(f = new FreeSpace(s));
        }
        return f;
    }

    /** True when no block touching this box does anything to an entity inside it (see {@link InertBlocks}). */
    public static boolean allInert(ServerLevel level, double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        int x0 = Mth.floor(minX - EPS), y0 = Mth.floor(minY - EPS), z0 = Mth.floor(minZ - EPS);
        int x1 = Mth.floor(maxX + EPS), y1 = Mth.floor(maxY + EPS), z1 = Mth.floor(maxZ + EPS);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > MAX_BLOCKS) return false;
        if (y0 < level.getMinY() || y1 > level.getMaxY()) return false;
        var cache = level.getChunkSource();
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            LevelChunk chunk = cache.getChunkNow(cx, cz);
            if (chunk == null) return false;
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                LevelChunkSection s = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (s.hasOnlyAir()) continue;
                FreeSpace f = of(s);
                if (f == null) return false;
                int mask = mask(x0 - (cx << 4), x1 - (cx << 4)), by = sy << 4, bz = cz << 4;
                for (int y = Math.max(y0 - by, 0), ye = Math.min(y1 - by, 15); y <= ye; y++)
                    for (int z = Math.max(z0 - bz, 0), ze = Math.min(z1 - bz, 15); z <= ze; z++)
                        if ((f.inert[y << 4 | z] & mask) != mask) return false;
            }
        }
        return true;
    }

    /**
     * Fills rows[y * n + z] (bit x) for the n*n*n blocks from (x0, y0, z0): set when the block may have a collision shape.
     * False when a chunk is not loaded or a section's bits are not built yet.
     */
    public static boolean solidRows(ServerLevel level, int x0, int y0, int z0, int n, int[] rows) {
        java.util.Arrays.fill(rows, 0);
        int x1 = x0 + n - 1, y1 = y0 + n - 1, z1 = z0 + n - 1;
        var cache = level.getChunkSource();
        boolean ready = true;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            LevelChunk chunk = cache.getChunkNow(cx, cz);
            if (chunk == null) return false;
            for (int sy = Math.max(y0 >> 4, level.getMinSectionY()); sy <= Math.min(y1 >> 4, level.getMaxSectionY()); sy++) {
                LevelChunkSection s = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                if (s.hasOnlyAir()) continue;
                FreeSpace f = of(s);
                if (f == null) { ready = false; continue; }
                int bx = cx << 4, by = sy << 4, bz = cz << 4, mask = mask(x0 - bx, x1 - bx);
                for (int y = Math.max(y0 - by, 0), ye = Math.min(y1 - by, 15); y <= ye; y++)
                    for (int z = Math.max(z0 - bz, 0), ze = Math.min(z1 - bz, 15); z <= ze; z++) {
                        int bits = ~f.free[y << 4 | z] & mask;
                        if (bits != 0) rows[(by + y - y0) * n + bz + z - z0] |= bx >= x0 ? bits << bx - x0 : bits >>> x0 - bx;
                    }
            }
        }
        return ready;
    }

    /** Bits a..b, cut to 0..15. */
    private static int mask(int a, int b) {
        a = Math.max(a, 0); b = Math.min(b, 15);
        return a > b ? 0 : (1 << b + 1) - (1 << a);
    }

    private static final double EPS = 1.0E-6;

    /**
     * Only classes that use Entity's own rule for which entities block them (boats and minecarts have their own), and
     * that don't stand on fluids (striders on lava): the bits count fluids as free.
     */
    private static final ClassValue<Boolean> USABLE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            return !net.minecraft.world.entity.player.Player.class.isAssignableFrom(c)
                    && InertBlocks.declarer(c, "canCollideWith", 1) == Entity.class
                    && InertBlocks.declarer(c, "canStandOnFluid", 1) == InertBlocks.declarer(LivingEntity.class.isAssignableFrom(c) ? LivingEntity.class : Entity.class, "canStandOnFluid", 1);
        }
    };
    private static boolean usable(Entity e) { return USABLE.get(e.getClass()); }

    static boolean clearOfOthers(ServerLevel level, Entity e, AABB box) {
        WorldBorder b = level.getWorldBorder();
        return b.isWithinBounds(box.inflate(4.0)) && !b.isInsideCloseToBorder(e, box) && HardNone.noneNear(level, box);
    }

    /** True: level.noCollision(e, box) is certainly true. False: not known, ask vanilla. */
    public static boolean certainlyFree(ServerLevel level, Entity e, AABB box) {
        if (!usable(e)) return false;
        boolean r = look(level, SCRATCH.get(), Mth.floor(box.minX - EPS), Mth.floor(box.minY - EPS), Mth.floor(box.minZ - EPS),
                Mth.floor(box.maxX + EPS), Mth.floor(box.maxY + EPS), Mth.floor(box.maxZ + EPS)) == FREE && clearOfOthers(level, e, box);
        if (r) fast++; else slow++;
        return r;
    }

    private static boolean clean(double d) { return d == 0.0 || Math.abs(d) > EPS; }

    /** Entity.collide(move) when only free blocks and full cubes are involved, or null when vanilla must work it out. */
    public static Vec3 collide(ServerLevel level, Entity e, Vec3 move) {
        if (!usable(e) || !clean(move.x) || !clean(move.y) || !clean(move.z)) return null;
        Vec3 r = collide0(level, e, e.getBoundingBox(), move);
        if (r != null) fast++; else slow++;
        return r;
    }

    /** Marks "the answer depends on the order vanilla visits the blocks in": let vanilla do it. */
    private static final double ASK = Double.NaN;
    /** Shapes.collide's "this is no distance at all". */
    private static final double TINY = 1.0E-7;

    private static Vec3 collide0(ServerLevel level, Entity e, AABB box, Vec3 move) {
        AABB sweep = box.expandTowards(move);
        Scratch s = SCRATCH.get();
        int found = look(level, s, Mth.floor(sweep.minX - EPS), Mth.floor(sweep.minY - EPS), Mth.floor(sweep.minZ - EPS),
                Mth.floor(sweep.maxX + EPS), Mth.floor(sweep.maxY + EPS), Mth.floor(sweep.maxZ + EPS));
        if (found == NO) return null;
        float step = e.maxUpStep();
        if (!clearOfOthers(level, e, step > 0.0F ? sweep.expandTowards(0.0, step, 0.0) : sweep)) return null;
        if (found == FREE) return move;
        onlyTouched(s, sweep);
        // Vanilla's order: y first, then the larger of x and z. Each axis stops at the nearest cube face in its way.
        double mx = move.x, my = move.y, mz = move.z;
        double x0 = box.minX, y0 = box.minY, z0 = box.minZ, x1 = box.maxX, y1 = box.maxY, z1 = box.maxZ;
        if (my != 0.0) {
            my = alongY(s, my, x0, y0, z0, x1, y1, z1);
            if (my != my) return null;
            if (my == 0.0 && mx == 0.0 && mz == 0.0) return Vec3.ZERO;
            y0 += my; y1 += my;
        }
        boolean zFirst = Math.abs(mx) < Math.abs(mz);
        if (zFirst) {
            mz = alongZ(s, mz, x0, y0, z0, x1, y1, z1);
            if (mz != mz) return null;
            z0 += mz; z1 += mz;
        }
        if (mx != 0.0) {
            mx = alongX(s, mx, x0, y0, z0, x1, y1, z1);
            if (mx != mx) return null;
            x0 += mx; x1 += mx;
        }
        if (!zFirst && mz != 0.0) {
            mz = alongZ(s, mz, x0, y0, z0, x1, y1, z1);
            if (mz != mz) return null;
        }
        if (step > 0.0F && (mx != move.x || mz != move.z) && (e.onGround() || my != move.y && move.y < 0.0)) {
            // Stepping up: vanilla tries every block edge from the feet up to the step height. With whole cubes and the
            // feet exactly on a block edge that is only the feet's own height, which changes nothing for a mob that
            // stands or lands. One that walks off an edge can get another answer from it: vanilla's to give.
            boolean lands = my != move.y && move.y < 0.0;
            double feet = lands ? box.minY + my : box.minY;
            if (step >= 1.0F || feet != Math.floor(feet) || !lands && my != 0.0) return null;
        }
        return new Vec3(mx, my, mz);
    }

    /**
     * Vanilla only looks at cubes that the swept box goes into. When the box would end exactly on a cube's face after
     * rounding, that cube does not count, although the distance to it can be a hair less than the move.
     */
    private static void onlyTouched(Scratch s, AABB sweep) {
        int xs = 0;
        for (int i = 0; i < 31; i++) if (sweep.minX < s.x0 + i + 1 && sweep.maxX > s.x0 + i) xs |= 1 << i;
        for (int y = 0; y < s.ny; y++) {
            boolean in = sweep.minY < s.y0 + y + 1 && sweep.maxY > s.y0 + y;
            for (int z = 0; z < s.nz; z++) s.rows[y * s.nz + z] &= in && sweep.minZ < s.z0 + z + 1 && sweep.maxZ > s.z0 + z ? xs : 0;
        }
    }

    private static boolean overlap(double sMin, double bMin, double bMax) { return !(bMax - TINY < sMin) && bMin + TINY < sMin + 1.0; }

    /** VoxelShape.collide for one cube face: {@code gap} is the signed distance to it, or the move itself if it is no obstacle. */
    private static double limit(double d, double sMin, double bMin, double bMax) {
        if (d > 0.0) {
            double gap = sMin - bMax;
            return !(bMax - TINY < sMin) || gap < -TINY || d < gap ? d : gap;
        }
        double gap = sMin + 1.0 - bMin;
        return bMin + TINY < sMin + 1.0 || gap > TINY || d > gap ? d : gap;
    }

    /**
     * Vanilla calls a remaining distance under 1e-7 zero as soon as it looks at another block after the one that caused
     * it. With two or more blocks causing it that is certain; with one it depends on the order.
     */
    private static double settle(double d, int hits) { return d == 0.0 ? 0.0 : Math.abs(d) >= TINY ? d : hits > 1 ? 0.0 : ASK; }

    private static double alongY(Scratch s, double d, double x0, double y0, double z0, double x1, double y1, double z1) {
        int xs = columns(s, x0, x1), hits = 0;
        double r = d;
        for (int z = 0; z < s.nz; z++) {
            if (!overlap(s.z0 + z, z0, z1)) continue;
            for (int y = 0; y < s.ny; y++) {
                int bits = s.rows[y * s.nz + z] & xs;
                if (bits == 0) continue;
                double m = limit(d, s.y0 + y, y0, y1);
                if (m == d) continue;
                if (m == r) hits += Integer.bitCount(bits); else if (d > 0.0 ? m < r : m > r) { r = m; hits = Integer.bitCount(bits); }
            }
        }
        return hits == 0 ? d : settle(r, hits);
    }

    private static double alongZ(Scratch s, double d, double x0, double y0, double z0, double x1, double y1, double z1) {
        int xs = columns(s, x0, x1), hits = 0;
        double r = d;
        for (int y = 0; y < s.ny; y++) {
            if (!overlap(s.y0 + y, y0, y1)) continue;
            for (int z = 0; z < s.nz; z++) {
                int bits = s.rows[y * s.nz + z] & xs;
                if (bits == 0) continue;
                double m = limit(d, s.z0 + z, z0, z1);
                if (m == d) continue;
                if (m == r) hits += Integer.bitCount(bits); else if (d > 0.0 ? m < r : m > r) { r = m; hits = Integer.bitCount(bits); }
            }
        }
        return hits == 0 ? d : settle(r, hits);
    }

    private static double alongX(Scratch s, double d, double x0, double y0, double z0, double x1, double y1, double z1) {
        int hits = 0;
        double r = d;
        for (int y = 0; y < s.ny; y++) {
            if (!overlap(s.y0 + y, y0, y1)) continue;
            for (int z = 0; z < s.nz; z++) {
                int bits = s.rows[y * s.nz + z];
                if (bits == 0 || !overlap(s.z0 + z, z0, z1)) continue;
                for (; bits != 0; bits &= bits - 1) {
                    double m = limit(d, s.x0 + Integer.numberOfTrailingZeros(bits), x0, x1);
                    if (m == d) continue;
                    if (m == r) hits++; else if (d > 0.0 ? m < r : m > r) { r = m; hits = 1; }
                }
            }
        }
        return hits == 0 ? d : settle(r, hits);
    }

    /** The x columns this box overlaps, as bits relative to the scratch rows. */
    private static int columns(Scratch s, double x0, double x1) {
        int bits = 0;
        for (int i = Math.max(Mth.floor(x0) - 1 - s.x0, 0), n = Mth.floor(x1) + 1 - s.x0; i <= n && i < 31; i++) if (overlap(s.x0 + i, x0, x1)) bits |= 1 << i;
        return bits;
    }
}
