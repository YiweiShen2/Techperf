// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.ai;

import dev.techperf.util.Verify;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

/**
 * Vanilla's getNearestEntity tests the targeting conditions (including a line-of-sight ray cast) on every candidate,
 * then keeps the nearest that passed, the earliest one on a tie. This tests the nearest candidate first and stops if it
 * passes; otherwise it runs vanilla's loop but skips candidates that are not strictly nearer than the best found so
 * far, which could never be picked. Same entity, fewer ray casts.
 */
public final class NearestTarget {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noNearestTargetSearch");

    private NearestTarget() {}

    public static <T extends LivingEntity> T find(ServerLevel level, List<? extends T> list, TargetingConditions cond,
                                                  LivingEntity self, double x, double y, double z) {
        int n = list.size();
        if (n < 2) return level.getNearestEntity(list, cond, self, x, y, z);
        double[] d = new double[n];
        int best = 0;
        for (int i = 0; i < n; i++) {
            d[i] = list.get(i).distanceToSqr(x, y, z);
            if (Double.compare(d[i], d[best]) < 0) best = i;   // the earliest of the nearest, like vanilla's strict <
        }
        T found = null;
        T first = list.get(best);
        if (cond.test(level, self, first)) found = first;
        else {
            // Vanilla's loop, minus the tests of candidates that could not beat the nearest one found so far.
            double bestD = Double.NaN;
            for (int i = 0; i < n; i++) {
                if (i == best) continue;
                if (found != null && !(d[i] < bestD)) continue;
                T e = list.get(i);
                if (cond.test(level, self, e)) { found = e; bestD = d[i]; }
            }
        }
        if (Verify.ON) {
            T ref = level.getNearestEntity(list, cond, self, x, y, z);
            Verify.check("target.nearest", ref == found, self);
        }
        return found;
    }
}
