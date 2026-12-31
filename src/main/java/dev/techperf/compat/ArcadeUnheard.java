// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

/** Added to Arcade's GlobalEventHandler: true when nothing would receive an event of this type. */
public interface ArcadeUnheard {
    boolean techperf$isUnheard(Class<?> type);
}
