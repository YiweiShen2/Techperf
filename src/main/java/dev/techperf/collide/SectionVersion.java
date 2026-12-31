// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

/** A counter on every chunk section that goes up whenever one of its blocks is set. */
public interface SectionVersion {
    int techperf$version();
    /**
     * Counts, per 4x4x4 cell of the section (x | z << 2 | y << 4), the block changes that can alter collisions. Null
     * until something asks for it with {@code create}.
     */
    int[] techperf$shapeCells(boolean create);
}
