// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.tnt;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;

/** Counts block changes (any chunk section, any level). Only compared for equality. */
public final class BlockEpoch {
    private static int value;
    private static final VarHandle VH;
    static {
        try { VH = MethodHandles.lookup().findStaticVarHandle(BlockEpoch.class, "value", int.class); }
        catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }
    private BlockEpoch() {}
    public static void bump() { VH.getAndAdd(1); }
    public static int get() { return (int) VH.getOpaque(); }
}
