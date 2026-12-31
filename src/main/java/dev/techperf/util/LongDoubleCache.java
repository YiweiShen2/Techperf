// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.util;

import java.util.Arrays;

/** Open-addressing long -> double map used as a per-search memo. Cleared between searches. */
public final class LongDoubleCache {
    private static final long EMPTY = Long.MIN_VALUE;
    private long[] keys;
    private double[] vals;
    private int mask, size;

    public LongDoubleCache(int cap) { alloc(cap); }

    private void alloc(int cap) {
        keys = new long[cap]; vals = new double[cap]; mask = cap - 1; size = 0;
        Arrays.fill(keys, EMPTY);
    }

    private static int mix(long k) { k *= 0x9E3779B97F4A7C15L; return (int) (k ^ (k >>> 32)); }

    /** @return index of key if present, else -(insertion index)-1 */
    public int find(long k) {
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == k) return i;
            if (kk == EMPTY) return -i - 1;
            i = (i + 1) & mask;
        }
    }

    public double valueAt(int i) { return vals[i]; }

    public void put(long k, double v) {
        if (k == EMPTY) return;
        int i = find(k);
        if (i >= 0) { vals[i] = v; return; }
        i = -i - 1; keys[i] = k; vals[i] = v;
        if (++size * 2 > keys.length) grow();
    }

    private void grow() {
        long[] ok = keys; double[] ov = vals;
        alloc(ok.length * 2);
        for (int j = 0; j < ok.length; j++) if (ok[j] != EMPTY) put(ok[j], ov[j]);
    }

    public void clear() {
        if (size == 0) return;
        if (keys.length > 4096) alloc(1024); else { Arrays.fill(keys, EMPTY); size = 0; }
    }
}
