// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.dim;

/**
 * Called at the start of every method of another mod that uses something all dimensions share (added by StateScan).
 * Kept apart from {@link DimThreads}: mods call it long before the game's classes may be loaded.
 */
public final class ModTurn {
    private ModTurn() {}
    /** Set when dimension threads first run. */
    static volatile boolean active;

    public static void take(String mod) { if (active) DimThreads.modTurn(mod); }
}
