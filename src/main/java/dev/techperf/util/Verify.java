// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.util;

import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Differential checking: with -Dtechperf.verify=true every fast path is also computed the vanilla way and compared. */
public final class Verify {
    public static final boolean ON = Boolean.getBoolean("techperf.verify");
    public static final Logger LOG = LoggerFactory.getLogger("techperf");
    private static final java.util.concurrent.ConcurrentHashMap<String, AtomicLong[]> STATS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void check(String what, boolean same, Object detail) {
        AtomicLong[] s = STATS.computeIfAbsent(what, k -> new AtomicLong[]{new AtomicLong(), new AtomicLong()});
        s[0].incrementAndGet();
        if (!same && s[1].incrementAndGet() <= 20) LOG.warn("[techperf verify] MISMATCH {}: {}", what, detail);
    }

    public static String report() {
        StringBuilder b = new StringBuilder();
        STATS.forEach((k, v) -> b.append(k).append(": checks=").append(v[0].get()).append(" mismatches=").append(v[1].get()).append("; "));
        return b.toString();
    }
}
