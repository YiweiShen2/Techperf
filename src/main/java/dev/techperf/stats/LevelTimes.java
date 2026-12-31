// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.stats;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

/** How long each dimension's own tick took over the last 100 ticks (5 seconds at 20 TPS). Server thread only. */
public final class LevelTimes {
    private LevelTimes() {}
    public static final int N = 100;
    private static final Map<ServerLevel, long[]> RING = new IdentityHashMap<>();
    private static final Map<ServerLevel, int[]> POS = new IdentityHashMap<>();

    public static void record(ServerLevel level, long nanos) {
        long[] r = RING.get(level);
        if (r == null) { RING.put(level, r = new long[N]); POS.put(level, new int[2]); }
        int[] p = POS.get(level);
        r[p[0]] = nanos;
        p[0] = (p[0] + 1) % N;
        if (p[1] < N) p[1]++;
    }

    private static String ms(double nanos) { return String.format("%.2f", nanos / 1e6); }

    public static List<String> lines(MinecraftServer server) {
        List<String> out = new ArrayList<>();
        double avg = server.getAverageTickTimeNanos() / 1e6;
        out.add(String.format("Server: %.2f ms per tick (up to %.1f TPS)", avg, avg <= 50.0 ? 20.0 : 1000.0 / avg));
        out.add("Each dimension's own tick, last " + N + " ticks (avg / max), entities, loaded chunks:");
        for (ServerLevel l : server.getAllLevels()) {
            long[] r = RING.get(l);
            int[] p = POS.get(l);
            int n = p == null ? 0 : p[1];
            long sum = 0, max = 0;
            for (int i = 0; i < n; i++) { sum += r[i]; max = Math.max(max, r[i]); }
            int entities = 0;
            for (Object ignored : l.getAllEntities()) entities++;
            out.add("  " + l.dimension().identifier() + ": " + (n == 0 ? "-" : ms((double) sum / n) + " / " + ms(max)) + " ms, "
                    + entities + " entities, " + l.getChunkSource().getLoadedChunksCount() + " chunks");
        }
        out.add(dev.techperf.dim.DimThreads.msptLine());
        return out;
    }
}
