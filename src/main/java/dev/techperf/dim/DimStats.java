// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.dim;

import dev.techperf.util.Verify;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.server.level.ServerLevel;

/**
 * Measurement only (-Dtechperf.dimStats=true): how much time each dimension's tick takes, how far into its tick a
 * dimension gets before it first creates an entity or touches another dimension (the point where a parallel tick
 * would have to wait), and how often dimensions send entities to each other.
 */
public final class DimStats {
    public static final boolean ON = Boolean.getBoolean("techperf.dimStats");
    static final class S { long ticks, nanos, beforeShared, sharedTicks, teleportsOut, teleportsToLater; }
    private static final Map<String, S> STATS = new LinkedHashMap<>();
    private static ServerLevel current; private static long start; private static boolean sharedSeen;
    private static java.util.List<ServerLevel> order;

    public static void begin(ServerLevel l) { current = l; start = System.nanoTime(); sharedSeen = false; }
    public static void end(ServerLevel l) {
        long d = System.nanoTime() - start;
        S s = STATS.computeIfAbsent(l.dimension().identifier().toString(), k -> new S());
        s.ticks++; s.nanos += d;
        if (!sharedSeen) s.beforeShared += d;
        current = null;
    }
    public static void shared(String what) {
        if (current == null || sharedSeen) return;
        sharedSeen = true;
        S s = STATS.computeIfAbsent(current.dimension().identifier().toString(), k -> new S());
        s.sharedTicks++; s.beforeShared += System.nanoTime() - start;
    }
    public static void teleport(ServerLevel from, ServerLevel to) {
        if (from == null || to == null || from == to) return;
        S s = STATS.computeIfAbsent(from.dimension().identifier().toString(), k -> new S());
        s.teleportsOut++;
        var levels = new java.util.ArrayList<ServerLevel>();
        from.getServer().getAllLevels().forEach(levels::add);
        if (levels.indexOf(to) > levels.indexOf(from)) s.teleportsToLater++;
    }
    public static String report() {
        StringBuilder b = new StringBuilder();
        STATS.forEach((k, s) -> b.append(k).append(": ms/tick=").append(String.format("%.3f", s.nanos / 1e6 / Math.max(1, s.ticks)))
                .append(" msBeforeFirstShared=").append(String.format("%.3f", s.beforeShared / 1e6 / Math.max(1, s.ticks)))
                .append(" ticksWithShared=").append(s.sharedTicks).append('/').append(s.ticks)
                .append(" teleportsOut=").append(s.teleportsOut).append(" toLaterDim=").append(s.teleportsToLater).append("; "));
        return b.toString();
    }
}
