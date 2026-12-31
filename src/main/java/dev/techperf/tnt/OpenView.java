// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.tnt;

import dev.techperf.collide.FreeSpace;
import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * How much of an entity an explosion can see (ServerExplosion.getSeenPercent), answered from a small bit map of the
 * blocks around the explosion. One bit per block says "no collision shape, nothing here can stop a ray". When every
 * block between the explosion and the entity is like that, the answer is 1 without casting a ray. Otherwise the rays
 * walk vanilla's path over the bits, and only blocks that have a shape are looked at, with vanilla's hit test.
 * The map belongs to one explosion and is thrown away when any block changes.
 */
public final class OpenView {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noOpenView");
    public static long open, walked, vanilla;

    /** Blocks to each side of the explosion: 8 for TNT's reach, plus the entity's own size. */
    private static final int R = 11, N = 2 * R + 1;
    private static final ThreadLocal<OpenView> LOCAL = ThreadLocal.withInitial(OpenView::new);

    /** Bit x of rows[y * N + z] is set when that block may stop a ray. */
    private final int[] rows = new int[N * N];
    private Vec3 center;
    private ServerLevel level;
    private int epoch, x0, y0, z0;
    private boolean usable;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();

    private static OpenView of(Vec3 center, Entity e) {
        if (!(e.level() instanceof ServerLevel level)) return null;
        OpenView v = LOCAL.get();
        int ep = BlockEpoch.get();
        if (v.center != center || v.level != level || v.epoch != ep) v.build(level, center, ep);
        return v.usable ? v : null;
    }

    /** True: nothing between the explosion and this entity can stop a ray, so its exposure is 1. */
    public static boolean open(Vec3 center, Entity e) {
        OpenView v = of(center, e);
        if (v == null || !(v.get(e, false) == 1.0F)) return false;
        open++;
        return true;
    }

    /** The exposure of this entity, or NaN when vanilla must work it out. */
    public static float seen(Vec3 center, Entity e) {
        OpenView v = of(center, e);
        float r = v == null ? Float.NaN : v.get(e, true);
        if (r != r) vanilla++; else walked++;
        return r;
    }

    /** Forgets the last explosion, so that its world is not kept alive. */
    public static void clear() {
        OpenView v = LOCAL.get();
        v.center = null; v.level = null;
    }

    private void build(ServerLevel level, Vec3 c, int ep) {
        this.level = level; center = c; epoch = ep;
        x0 = Mth.floor(c.x) - R; y0 = Mth.floor(c.y) - R; z0 = Mth.floor(c.z) - R;
        usable = Math.abs(c.x) < 2.9E7 && Math.abs(c.z) < 2.9E7 && FreeSpace.solidRows(level, x0, y0, z0, N, rows);
    }

    private float get(Entity e, boolean cast) {
        AABB b = e.getBoundingBox();
        double sx = b.maxX - b.minX, sy = b.maxY - b.minY, sz = b.maxZ - b.minZ;
        double xs = 1.0 / (sx * 2.0 + 1.0), ys = 1.0 / (sy * 2.0 + 1.0), zs = 1.0 / (sz * 2.0 + 1.0);
        double xo = (1.0 - Math.floor(1.0 / xs) * xs) / 2.0, zo = (1.0 - Math.floor(1.0 / zs) * zs) / 2.0;
        if (!(xs > 0.0 && ys > 0.0 && zs > 0.0)) return Float.NaN;
        double cx = center.x, cy = center.y, cz = center.z;
        // every ray stays inside this box; the margin covers vanilla's 1e-7 overshoot at both ends
        int ax = Mth.floor(Math.min(b.minX, cx) - 1.0E-5) - x0, bx = Mth.floor(Math.max(b.maxX + xo, cx) + 1.0E-5) - x0;
        int ay = Mth.floor(Math.min(b.minY, cy) - 1.0E-5) - y0, by = Mth.floor(Math.max(b.maxY, cy) + 1.0E-5) - y0;
        int az = Mth.floor(Math.min(b.minZ, cz) - 1.0E-5) - z0, bz = Mth.floor(Math.max(b.maxZ + zo, cz) + 1.0E-5) - z0;
        if (ax < 0 || ay < 0 || az < 0 || bx >= N || by >= N || bz >= N) return Float.NaN;
        if (clear(ax, ay, az, bx, by, bz)) return 1.0F;
        if (!cast) return Float.NaN;

        CollisionContext ctx = null;
        int hits = 0, count = 0;
        for (double xx = 0.0; xx <= 1.0; xx += xs) for (double yy = 0.0; yy <= 1.0; yy += ys) for (double zz = 0.0; zz <= 1.0; zz += zs) {
            double x = Mth.lerp(xx, b.minX, b.maxX) + xo, y = Mth.lerp(yy, b.minY, b.maxY), z = Mth.lerp(zz, b.minZ, b.maxZ) + zo;
            count++;
            if (x == cx && y == cy && z == cz) { hits++; continue; }
            if (ctx == null) ctx = CollisionContext.of(e);
            if (reaches(x, y, z, cx, cy, cz, ctx)) hits++;
        }
        return (float) hits / count;
    }

    private boolean clear(int ax, int ay, int az, int bx, int by, int bz) {
        int mask = (1 << bx + 1) - (1 << ax);
        for (int y = ay; y <= by; y++) for (int z = az, i = y * N + az; z <= bz; z++, i++) if ((rows[i] & mask) != 0) return false;
        return true;
    }

    /** BlockGetter.traverseBlocks with the same arithmetic; true when no block stops the ray. */
    private boolean reaches(double x, double y, double z, double cx, double cy, double cz, CollisionContext ctx) {
        double toX = Mth.lerp(-1.0E-7, cx, x), toY = Mth.lerp(-1.0E-7, cy, y), toZ = Mth.lerp(-1.0E-7, cz, z);
        double fromX = Mth.lerp(-1.0E-7, x, cx), fromY = Mth.lerp(-1.0E-7, y, cy), fromZ = Mth.lerp(-1.0E-7, z, cz);
        int bx = Mth.floor(fromX), by = Mth.floor(fromY), bz = Mth.floor(fromZ);
        if (stops(bx, by, bz, x, y, z, ctx)) return false;
        double dx = toX - fromX, dy = toY - fromY, dz = toZ - fromZ;
        int gx = Mth.sign(dx), gy = Mth.sign(dy), gz = Mth.sign(dz);
        double ddx = gx == 0 ? Double.MAX_VALUE : gx / dx, ddy = gy == 0 ? Double.MAX_VALUE : gy / dy, ddz = gz == 0 ? Double.MAX_VALUE : gz / dz;
        double tx = ddx * (gx > 0 ? 1.0 - Mth.frac(fromX) : Mth.frac(fromX));
        double ty = ddy * (gy > 0 ? 1.0 - Mth.frac(fromY) : Mth.frac(fromY));
        double tz = ddz * (gz > 0 ? 1.0 - Mth.frac(fromZ) : Mth.frac(fromZ));
        while (tx <= 1.0 || ty <= 1.0 || tz <= 1.0) {
            if (tx < ty) {
                if (tx < tz) { bx += gx; tx += ddx; } else { bz += gz; tz += ddz; }
            } else if (ty < tz) { by += gy; ty += ddy; } else { bz += gz; tz += ddz; }
            if (stops(bx, by, bz, x, y, z, ctx)) return false;
        }
        return true;
    }

    private boolean stops(int bx, int by, int bz, double x, double y, double z, CollisionContext ctx) {
        int i = bx - x0, j = by - y0, k = bz - z0;
        // rounding can carry a ray one step past its end; anything off the map is simply looked at
        if ((i | j | k) >= 0 && i < N && j < N && k < N && (rows[j * N + k] >>> i & 1) == 0) return false;
        pos.set(bx, by, bz);
        VoxelShape s = level.getBlockState(pos).getCollisionShape(level, pos, ctx);
        return !s.isEmpty() && s.clip(new Vec3(x, y, z), center, pos) != null;
    }

    /** Checks an answer against the normal calculation when verification is on. */
    public static void check(float mine, float real, Entity e) {
        Verify.check("tnt.openView", Float.floatToRawIntBits(mine) == Float.floatToRawIntBits(real), "map=" + mine + " real=" + real + " " + e);
    }
}
