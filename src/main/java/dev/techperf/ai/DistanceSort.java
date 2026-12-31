// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.ai;

import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.world.entity.Entity;

/**
 * list.sort(Comparator.comparingDouble(from::distanceToSqr)) with each distance computed once instead of twice per
 * comparison. The keys are the same doubles compared with the same Double.compare, and both sorts are stable, so the
 * order is identical, ties included. Paper does the same in its sensor patches.
 */
public final class DistanceSort {
    private DistanceSort() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noSensorDistanceSort");

    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void sort(List list, Comparator vanilla, Entity from) {
        int n = list.size();
        if (!ENABLED || n < 2) { list.sort(vanilla); return; }
        List ref = Verify.ON ? new ArrayList(list) : null;
        Object[] a = list.toArray();
        double[] k = new double[n];
        for (int i = 0; i < n; i++) k[i] = from.distanceToSqr((Entity) a[i]);
        int[] idx = KeySort.sort(k, n);
        for (int i = 0; i < n; i++) list.set(i, a[idx[i]]);
        if (ref != null) {
            ref.sort(vanilla);
            Verify.check("sensor.distanceSort", ref.equals(list), from);
        }
    }
}
