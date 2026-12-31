// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.tnt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.util.Verify;
import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Exposure memo for one explosion. Stacked TNT (and stacked falling blocks or items) all sit in the same box, and
 * the explosion computes the same exposure ray test for each of them. The result depends only on:
 * the explosion centre (fixed for one explosion), the entity's box, the blocks, and the entity's collision context.
 * For TNT, falling blocks and items the context is: entity class and type, bottom y (part of the box),
 * isDescending, and fallDistance (powder snow). All are in the key; any block change anywhere clears the memo.
 */
public final class SeenMemo {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noTntSeenMemo");
    public static final AtomicLong hits = new AtomicLong(), misses = new AtomicLong();
    private static final int N = 8;
    private final double[] box = new double[N * 6];
    private final double[] fall = new double[N];
    private final double[] y = new double[N];
    private final Object[] type = new Object[N];
    private final Class<?>[] cls = new Class<?>[N];
    private final boolean[] desc = new boolean[N];
    private final float[] val = new float[N];
    private int n, next, epoch;
    private Vec3 center;

    public static boolean eligible(Entity e) {
        Class<?> c = e.getClass();
        return c == PrimedTnt.class || c == FallingBlockEntity.class || c == ItemEntity.class;
    }

    public float get(Vec3 c, Entity e, Operation<Float> original) {
        int ep = BlockEpoch.get();
        if (ep != epoch || c != center) { n = 0; next = 0; epoch = ep; center = c; }
        AABB b = e.getBoundingBox();
        double fd = e.fallDistance, ey = e.getY();
        boolean d = e.isDescending();
        Class<?> k = e.getClass();
        Object t = e.getType();
        for (int i = 0; i < n; i++) {
            int o = i * 6;
            if (cls[i] == k && type[i] == t && desc[i] == d && fall[i] == fd && y[i] == ey
                    && box[o] == b.minX && box[o + 1] == b.minY && box[o + 2] == b.minZ
                    && box[o + 3] == b.maxX && box[o + 4] == b.maxY && box[o + 5] == b.maxZ) {
                float v = val[i];
                if (Verify.ON) {
                    float r = original.call(c, e);
                    Verify.check("tnt.seenMemo", Float.floatToRawIntBits(r) == Float.floatToRawIntBits(v), "memo=" + v + " real=" + r + " " + e);
                    return r;
                }
                hits.incrementAndGet();
                return v;
            }
        }
        float r = original.call(c, e);
        if (BlockEpoch.get() != ep) { n = 0; return r; }   // the computation itself changed blocks (never in vanilla)
        int i = n < N ? n++ : (next++ & (N - 1));
        int o = i * 6;
        box[o] = b.minX; box[o + 1] = b.minY; box[o + 2] = b.minZ; box[o + 3] = b.maxX; box[o + 4] = b.maxY; box[o + 5] = b.maxZ;
        cls[i] = k; type[i] = t; desc[i] = d; fall[i] = fd; y[i] = ey; val[i] = r;
        misses.incrementAndGet();
        return r;
    }
}
