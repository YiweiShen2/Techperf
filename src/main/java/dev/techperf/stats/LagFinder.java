// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.stats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/**
 * Finds what makes the tick slow. {@link #census} counts entities and ticking block entities by type and by chunk
 * (instant, no timing). {@code /techperf lag} times every entity, block entity and scheduled block tick for a few
 * seconds and lists the most expensive types and chunks. It only measures; nothing is skipped or changed.
 */
public final class LagFinder {
    private LagFinder() {}

    /** Per level, written only by the thread ticking that level. */
    static final class Data {
        final HashMap<String, long[]> types = new HashMap<>();      // "entity minecraft:zombie" -> {nanos, ticks}
        final HashMap<Long, HashMap<String, long[]>> chunks = new HashMap<>();
        long total;

        void add(String type, long chunk, long nanos) {
            try { add0(type, chunk, nanos); } catch (Throwable ignored) { }
        }

        private void add0(String type, long chunk, long nanos) {
            long[] t = types.computeIfAbsent(type, k -> new long[2]);
            t[0] += nanos; t[1]++;
            long[] c = chunks.computeIfAbsent(chunk, k -> new HashMap<>()).computeIfAbsent(type, k -> new long[2]);
            c[0] += nanos; c[1]++;
            total += nanos;
        }
    }

    private static volatile Map<ServerLevel, Data> data;   // non-null while measuring
    private static int endTick, startTick;
    private static CommandSourceStack requester;
    public static List<String> lastResult = List.of();

    public static boolean on() { return data != null; }

    public static void start(MinecraftServer server, int seconds, CommandSourceStack src) {
        Map<ServerLevel, Data> m = new IdentityHashMap<>();
        for (ServerLevel l : server.getAllLevels()) m.put(l, new Data());
        startTick = server.getTickCount();
        endTick = startTick + seconds * 20;
        requester = src;
        data = m;
    }

    private static Data of(ServerLevel l) {
        Map<ServerLevel, Data> m = data;
        return m == null ? null : m.get(l);
    }

    public static void entity(ServerLevel l, Entity e, long nanos) {
        Data d = of(l);
        try { if (d != null) d.add("entity " + net.minecraft.world.entity.EntityType.getKey(e.getType()), e.chunkPosition().pack(), nanos); } catch (Throwable ignored) { }
    }

    /** Ticks one block entity and records its time (type and position read first: a piston finishing has none after). */
    public static void timedTick(ServerLevel sl, net.minecraft.world.level.block.entity.TickingBlockEntity be) {
        String type; net.minecraft.core.BlockPos pos;
        try { type = be.getType(); pos = be.getPos(); } catch (Throwable t) { type = null; pos = null; }
        long t0 = System.nanoTime();
        be.tick();
        if (type != null && pos != null) blockEntity(sl, type, pos, System.nanoTime() - t0);
    }

    public static void blockEntity(ServerLevel l, String type, net.minecraft.core.BlockPos pos, long nanos) {
        Data d = of(l);
        try { if (d != null) d.add("block entity " + type, net.minecraft.world.level.ChunkPos.pack(pos), nanos); } catch (Throwable ignored) { }
    }

    public static void blockTick(ServerLevel l, net.minecraft.core.BlockPos pos, net.minecraft.world.level.block.Block b, long nanos) {
        Data d = of(l);
        try { if (d != null) d.add("block tick " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(b), net.minecraft.world.level.ChunkPos.pack(pos), nanos); } catch (Throwable ignored) { }
    }

    public static void chunk(ServerLevel l, String what, long chunkPos, long nanos) {
        Data d = of(l);
        try { if (d != null) d.add(what, chunkPos, nanos); } catch (Throwable ignored) { }
    }

    /** Server thread, end of every tick. */
    public static void endOfTick(MinecraftServer server) {
        Map<ServerLevel, Data> m = data;
        if (m == null || server.getTickCount() < endTick) return;
        data = null;
        lastResult = format(m, server.getTickCount() - startTick);
        java.nio.file.Path out = server.getServerDirectory().resolve("techperf-lag.txt");
        String where;
        try { java.nio.file.Files.write(out, lastResult); where = "Full list in " + out.toAbsolutePath().normalize() + " and in /techperf report."; }
        catch (java.io.IOException e) { where = "Could not write techperf-lag.txt: " + e.getMessage(); }
        CommandSourceStack src = requester;
        requester = null;
        if (src != null) {
            int shown = 0;
            for (String line : lastResult) {
                if (shown++ >= 18) break;
                src.sendSuccess(() -> Component.literal(line), false);
            }
            String w = where;
            src.sendSuccess(() -> Component.literal(w), false);
        }
    }

    private static List<String> format(Map<ServerLevel, Data> m, int ticks) {
        List<String> r = new ArrayList<>();
        double per = Math.max(1, ticks) * 1e6;
        r.add("Lag finder: " + ticks + " ticks measured. Times are milliseconds per tick, averaged over the measurement.");
        for (var en : m.entrySet()) {
            Data d = en.getValue();
            if (d.total == 0) continue;
            String dim = en.getKey().dimension().identifier().toString();
            r.add("");
            r.add("== " + dim + ": " + fmt(d.total / per) + " ms per tick in entities, block entities, block ticks, random ticks and spawning");
            r.add("Most expensive types (ms per tick, share, how many ran each tick, microseconds each):");
            d.types.entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(20).forEach(e -> {
                long[] v = e.getValue();
                r.add(String.format("  %7s ms  %4.0f%%  %7.1f  %6.1f us  %s", fmt(v[0] / per), 100.0 * v[0] / d.total,
                        v[1] / (double) Math.max(1, ticks), v[0] / 1000.0 / Math.max(1, v[1]), e.getKey()));
            });
            areas(r, en.getKey(), d, per);
            r.add("Most expensive chunks (block coordinates of the chunk's corner; what costs most there, xN = how many per tick):");
            d.chunks.entrySet().stream()
                    .sorted((a, b) -> Long.compare(sum(b.getValue()), sum(a.getValue()))).limit(15).forEach(e -> {
                        net.minecraft.world.level.ChunkPos cp = net.minecraft.world.level.ChunkPos.unpack(e.getKey());
                        StringBuilder sb = new StringBuilder();
                        e.getValue().entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(3)
                                .forEach(t -> sb.append(sb.length() == 0 ? "" : ", ").append(t.getKey()).append(" x").append(String.format("%.1f", t.getValue()[1] / (double) Math.max(1, ticks))));
                        r.add(String.format("  %7s ms  x=%d z=%d  %s", fmt(sum(e.getValue()) / per), cp.getMinBlockX(), cp.getMinBlockZ(), sb));
                    });
        }
        return r;
    }

    /** Sums each chunk's cost into the nearest player (real or bot) within 12 chunks, so you can see what each one costs. */
    private static void areas(List<String> r, ServerLevel l, Data d, double per) {
        List<net.minecraft.server.level.ServerPlayer> ps = new ArrayList<>(l.players());
        if (ps.isEmpty()) return;
        HashMap<String, HashMap<String, long[]>> by = new HashMap<>();
        for (var e : d.chunks.entrySet()) {
            int cx = net.minecraft.world.level.ChunkPos.getX(e.getKey()), cz = net.minecraft.world.level.ChunkPos.getZ(e.getKey());
            String best = null; long bd = Long.MAX_VALUE;
            for (var p : ps) {
                long dx = (p.getBlockX() >> 4) - cx, dz = (p.getBlockZ() >> 4) - cz;
                long dd = Math.max(Math.abs(dx), Math.abs(dz));
                if (dd <= 12 && dd < bd) { bd = dd; best = p.getGameProfile().name(); }
            }
            if (best == null) best = "(no player within 12 chunks: spawn chunks, forceloaded or loaded by something else)";
            HashMap<String, long[]> m = by.computeIfAbsent(best, k -> new HashMap<>());
            for (var t : e.getValue().entrySet()) {
                long[] v = m.computeIfAbsent(t.getKey(), k -> new long[2]);
                v[0] += t.getValue()[0]; v[1] += t.getValue()[1];
            }
        }
        r.add("Cost by the nearest player or bot (chunks within 12 chunks of them; biggest parts):");
        by.entrySet().stream().sorted((a, b) -> Long.compare(sum(b.getValue()), sum(a.getValue()))).forEach(e -> {
            StringBuilder sb = new StringBuilder();
            e.getValue().entrySet().stream().sorted((a, b) -> Long.compare(b.getValue()[0], a.getValue()[0])).limit(4)
                    .forEach(t -> sb.append(sb.length() == 0 ? "" : ", ").append(t.getKey().replace("minecraft:", "")).append(' ').append(fmt(t.getValue()[0] / per)));
            r.add(String.format("  %7s ms  %s: %s", fmt(sum(e.getValue()) / per), e.getKey(), sb));
        });
    }

    private static long sum(HashMap<String, long[]> m) { long s = 0; for (long[] v : m.values()) s += v[0]; return s; }

    private static String fmt(double v) { return String.format("%.2f", v); }

    /** Instant counts, no timing: entities and ticking block entities by type and by chunk. Server thread. */
    public static List<String> census(MinecraftServer server) {
        List<String> r = new ArrayList<>();
        for (ServerLevel l : server.getAllLevels()) {
            HashMap<String, Integer> types = new HashMap<>();
            HashMap<Long, HashMap<String, Integer>> chunks = new HashMap<>();
            int n = 0;
            for (Entity e : l.getAllEntities()) {
                String t = net.minecraft.world.entity.EntityType.getKey(e.getType()).toString();
                types.merge(t, 1, Integer::sum);
                chunks.computeIfAbsent(e.chunkPosition().pack(), k -> new HashMap<>()).merge(t, 1, Integer::sum);
                n++;
            }
            HashMap<String, Integer> bes = new HashMap<>();
            for (TickingBlockEntity be : ((dev.techperf.mixin.stats.LevelTickersAccessor) l).techperf$blockEntityTickers())
                if (!be.isRemoved()) bes.merge(be.getType(), 1, Integer::sum);
            r.add("  " + l.dimension().identifier() + ": " + n + " entities, " + bes.values().stream().mapToInt(i -> i).sum() + " ticking block entities");
            r.add("    Entities by type: " + top(types, 15));
            r.add("    Chunks with the most entities (block coordinates of the chunk's corner):");
            chunks.entrySet().stream().sorted((a, b) -> Integer.compare(total(b.getValue()), total(a.getValue()))).limit(10).forEach(e -> {
                net.minecraft.world.level.ChunkPos cp = net.minecraft.world.level.ChunkPos.unpack(e.getKey());
                r.add("      " + total(e.getValue()) + " at x=" + cp.getMinBlockX() + " z=" + cp.getMinBlockZ() + ": " + top(e.getValue(), 4));
            });
            if (!bes.isEmpty()) r.add("    Ticking block entities by type: " + top(bes, 12));
        }
        return r;
    }

    private static int total(HashMap<String, Integer> m) { int s = 0; for (int v : m.values()) s += v; return s; }

    private static String top(HashMap<String, Integer> m, int n) {
        StringBuilder sb = new StringBuilder();
        m.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(n)
                .forEach(e -> sb.append(sb.length() == 0 ? "" : ", ").append(e.getKey().replace("minecraft:", "")).append(' ').append(e.getValue()));
        if (m.size() > n) sb.append(", ... (").append(m.size() - n).append(" more types)");
        return sb.toString();
    }
}
