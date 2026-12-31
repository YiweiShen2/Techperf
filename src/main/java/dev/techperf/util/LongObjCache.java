// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.util;

import java.util.Arrays;

/** Open-addressing long -> Object map used as a per-search memo. Cleared between searches. */
public final class LongObjCache<V> {
    private static final long EMPTY = Long.MIN_VALUE;
    private long[] keys;
    private Object[] vals;
    private int mask, size;

    public LongObjCache(int cap) { alloc(cap); }

    private void alloc(int cap) {
        keys = new long[cap]; vals = new Object[cap]; mask = cap - 1; size = 0;
        Arrays.fill(keys, EMPTY);
    }

    private static int mix(long k) { k *= 0x9E3779B97F4A7C15L; return (int) (k ^ (k >>> 32)); }

    @SuppressWarnings("unchecked")
    public V get(long k) {
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == k) return (V) vals[i];
            if (kk == EMPTY) return null;
            i = (i + 1) & mask;
        }
    }

    public void put(long k, V v) {
        if (k == EMPTY) return;
        int i = mix(k) & mask;
        while (true) {
            long kk = keys[i];
            if (kk == k) { vals[i] = v; return; }
            if (kk == EMPTY) break;
            i = (i + 1) & mask;
        }
        keys[i] = k; vals[i] = v;
        if (++size * 2 > keys.length) grow();
    }

    @SuppressWarnings("unchecked")
    private void grow() {
        long[] ok = keys; Object[] ov = vals;
        alloc(ok.length * 2);
        for (int j = 0; j < ok.length; j++) if (ok[j] != EMPTY) put(ok[j], (V) ov[j]);
    }

    public void clear() {
        if (size == 0) return;
        if (keys.length > 4096) alloc(1024);
        else { Arrays.fill(keys, EMPTY); Arrays.fill(vals, null); size = 0; }
    }
}
