// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.measure;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;

/** Measurement only (-Dtechperf.measureRandom=true): which entity ticks draw from their level's shared random. */
public final class SharedRandomStats {
    public static final boolean ON = Boolean.getBoolean("techperf.measureRandom");
    public static RandomSource levelRandom;
    public static Entity current;
    public static boolean usedThisTick;
    public static final Map<String, long[]> PER_TYPE = new HashMap<>();   // [entity ticks, ticks that used shared random]
    public static final Map<String, Long> CALLERS = new HashMap<>();
    private static final StackWalker WALKER = StackWalker.getInstance();

    public static void onDraw() {
        if (current == null) return;
        usedThisTick = true;
        String caller = WALKER.walk(s -> s.skip(2)
                .filter(f -> !f.getClassName().contains("techperf"))
                .limit(7).map(f -> f.getClassName().substring(f.getClassName().lastIndexOf('.') + 1) + "." + f.getMethodName())
                .reduce((a, c) -> a + ">" + c).orElse("?"));
        CALLERS.merge(current.getType().toShortString() + " <- " + caller, 1L, Long::sum);
    }

    public static String report() {
        StringBuilder b = new StringBuilder("shared-random use per entity type (ticks, ticks using it, %): ");
        PER_TYPE.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue()[0], a.getValue()[0])).limit(15)
                .forEach(e -> b.append(e.getKey()).append(' ').append(e.getValue()[0]).append('/').append(e.getValue()[1])
                        .append(String.format(" (%.1f%%); ", 100.0 * e.getValue()[1] / Math.max(1, e.getValue()[0]))));
        b.append(" | top callers: ");
        CALLERS.entrySet().stream().sorted((a, c) -> Long.compare(c.getValue(), a.getValue())).limit(25)
                .forEach(e -> b.append(e.getKey()).append('=').append(e.getValue()).append("; "));
        return b.toString();
    }
}
