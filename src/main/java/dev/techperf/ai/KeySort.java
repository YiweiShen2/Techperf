// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.ai;

/**
 * Stable sort of the indices 0..n-1 by double keys, compared with Double.compare. Stable like List.sort (TimSort), so
 * equal keys keep their original order. Insertion sort on runs of 32, then bottom-up merging; no comparator objects.
 */
final class KeySort {
    private KeySort() {}

    private static final ThreadLocal<int[][]> TMP = ThreadLocal.withInitial(() -> new int[2][64]);

    /** Returns an array whose first n entries are the sorted indices (valid until the next call on this thread). */
    static int[] sort(double[] k, int n) {
        int[][] t = TMP.get();
        if (t[0].length < n) { int c = Math.max(n, t[0].length * 2); t[0] = new int[c]; t[1] = new int[c]; }
        int[] a = t[0], b = t[1];
        for (int i = 0; i < n; i++) a[i] = i;
        final int RUN = 32;
        for (int lo = 0; lo < n; lo += RUN) {
            int hi = Math.min(lo + RUN, n);
            for (int i = lo + 1; i < hi; i++) {
                int v = a[i]; double kv = k[v]; int j = i - 1;
                while (j >= lo && Double.compare(k[a[j]], kv) > 0) { a[j + 1] = a[j]; j--; }
                a[j + 1] = v;
            }
        }
        for (int w = RUN; w < n; w <<= 1) {
            for (int lo = 0; lo < n; lo += w << 1) {
                int mid = Math.min(lo + w, n), hi = Math.min(lo + (w << 1), n), i = lo, j = mid, o = lo;
                while (i < mid && j < hi) b[o++] = Double.compare(k[a[j]], k[a[i]]) < 0 ? a[j++] : a[i++];
                while (i < mid) b[o++] = a[i++];
                while (j < hi) b[o++] = a[j++];
            }
            int[] s = a; a = b; b = s;
        }
        t[0] = a; t[1] = b;
        return a;
    }
}
