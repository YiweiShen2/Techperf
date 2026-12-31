// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.becompact;

import dev.techperf.stats.LagFinder;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;

/**
 * Level.tickBlockEntities walks blockEntityTickers and calls Iterator.remove() on each removed ticker; ArrayList.remove
 * shifts the whole tail, so unloading many block entities at once costs (removed x remaining). This runs the same walk
 * in one pass: each ticker is reached in the same order, isRemoved() is checked when it is reached, a removed ticker
 * is dropped, a kept one is moved down to the write index and then ticked exactly as vanilla would. New tickers added
 * while ticking still go to pendingBlockEntityTickers (vanilla's tickingBlockEntities flag is untouched).
 * If a tick throws, the unread rest is moved down before the exception continues, so the list stays whole.
 *
 * shouldTickBlocksAt: a null position (Lithium's sleeping wrapper) counts as not tickable, as Lithium does; the answer
 * is remembered per chunk during the walk, as Lithium does (ticking range only changes when the chunk map updates).
 */
public final class BeCompact {
    public static final boolean ON = !Boolean.getBoolean("techperf.noBeCompact");
    public static long removed, passes;

    public static void run(Level level, List<TickingBlockEntity> list, boolean runsNormally) {
        int n = list.size();
        List<TickingBlockEntity> expect = Verify.ON ? new ArrayList<>(n) : null;
        int w = 0, next = 0;
        long lastChunk = Long.MIN_VALUE; boolean lastOk = false;
        ServerLevel sl = level instanceof ServerLevel s ? s : null;
        boolean lag = sl != null && LagFinder.on();
        try {
            while (next < n) {
                TickingBlockEntity t = list.get(next);
                if (t.isRemoved()) { next++; removed++; continue; }
                if (w != next) list.set(w, t);
                w++;
                next++;
                if (expect != null) expect.add(t);
                if (runsNormally) {
                    BlockPos pos = t.getPos();
                    boolean ok;
                    if (pos == null) ok = false;
                    else {
                        long c = (long) (pos.getX() >> 4) & 0xFFFFFFFFL | ((long) (pos.getZ() >> 4) & 0xFFFFFFFFL) << 32;
                        if (c == lastChunk) ok = lastOk;
                        else { ok = level.shouldTickBlocksAt(pos); lastChunk = c; lastOk = ok; }
                    }
                    if (ok) {
                        if (lag) LagFinder.timedTick(sl, t);
                        else t.tick();
                    }
                }
            }
        } finally {
            // keep the list whole even if a tick threw: move the unread rest [next, n) down behind the kept ones
            if (w < next) {
                for (int i = next; i < n; i++) list.set(w++, list.get(i));
                list.subList(w, n).clear();
            }
            passes++;
        }
        if (expect != null) Verify.check("be.compact", expect.equals(list), n);
    }
}
