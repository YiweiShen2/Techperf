// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

/** Goes up whenever any Arcade listener or listener provider is added or removed (before and after the change). */
public final class ArcadeGen {
    private ArcadeGen() {}
    public static volatile int GEN;
    public static long cacheHits;
    public static void bump() { GEN++; }
}
