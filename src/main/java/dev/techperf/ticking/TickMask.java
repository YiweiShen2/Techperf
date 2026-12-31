// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.ticking;

import dev.techperf.util.Verify;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Per chunk, one bit per section saying whether the section has anything that random-ticks. Chunk ticking checks every
 * section of every ticking chunk each tick, and loading each section object from memory is what costs time; the bits
 * live in the chunk object, which is already loaded.
 *
 * Exactness: a bit is used only while (a) the section object at that index is the one the bits were computed from and
 * (b) no section reported a change of its random-ticking state since. Sections report from setBlockState and
 * recalcBlockCounts, the only two places vanilla changes the counters. Otherwise the section is asked directly.
 */
public final class TickMask {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noTickMask");

    public interface ChunkHolder {
        long techperf$mask();
        void techperf$setMask(long m);
        boolean techperf$dirty();
        void techperf$setDirty(boolean d);
        LevelChunkSection[] techperf$snap();
        void techperf$setSnap(LevelChunkSection[] s);
    }

    public interface SectionHolder {
        void techperf$own(ChunkHolder owner, int index);
    }

    private static boolean warned;

    public static boolean isRandomlyTicking(LevelChunkSection s, LevelChunk chunk, int idx) {
        if (!ENABLED) return s.isRandomlyTicking();
        ChunkHolder h = (ChunkHolder) chunk;
        LevelChunkSection[] snap = h.techperf$snap();
        if (snap == null || h.techperf$dirty() || idx < 0 || idx >= snap.length || snap[idx] != s) {
            if (!rebuild(h, chunk)) return s.isRandomlyTicking();
            snap = h.techperf$snap();
            if (idx < 0 || idx >= snap.length || snap[idx] != s) {
                if (!warned) { warned = true; Verify.LOG.warn("[techperf] chunk tick mask: section index mismatch, falling back"); }
                return s.isRandomlyTicking();
            }
        }
        boolean bit = (h.techperf$mask() >>> idx & 1L) != 0;
        if (Verify.ON) Verify.check("tick.sectionMask", bit == s.isRandomlyTicking(), chunk.getPos());
        return bit;
    }

    private static boolean rebuild(ChunkHolder h, LevelChunk chunk) {
        LevelChunkSection[] secs = chunk.getSections();
        if (secs.length > 64) return false;
        long m = 0;
        for (int i = 0; i < secs.length; i++) {
            LevelChunkSection s = secs[i];
            ((SectionHolder) s).techperf$own(h, i);
            if (s.isRandomlyTicking()) m |= 1L << i;
        }
        h.techperf$setMask(m);
        h.techperf$setSnap(secs.clone());
        h.techperf$setDirty(false);
        return true;
    }

    /** Called by a section after its counters may have changed. */
    public static void changed(ChunkHolder owner, int idx, boolean nowTicking) {
        if (owner == null) return;
        boolean bit = (owner.techperf$mask() >>> idx & 1L) != 0;
        if (bit != nowTicking) owner.techperf$setDirty(true);
    }
}
