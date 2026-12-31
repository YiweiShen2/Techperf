// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.tags;

import dev.techperf.util.Verify;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Movement code asks the same few block tags every tick for every mob (fences and walls in Entity.getOnPos, climbable in
 * the step and climbing checks). The answers for each block state are remembered in the state itself and dropped
 * whenever any tag is rebound (a datapack /reload), so they always match BlockState.is(tag).
 * Off: -Dtechperf.noStateTagBits=true
 */
public final class StateTagBits {
    private StateTagBits() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noStateTagBits");
    /** Bumped whenever tags are bound. */
    public static volatile int epoch = 1;

    public interface Holder { int techperf$tagBits(); void techperf$setTagBits(int v); int techperf$leafDist(); void techperf$setLeafDist(int v); }

    public static final boolean LEAF_DIST = !Boolean.getBoolean("techperf.noLeafDistBits");

    /** LeavesBlock.getDistanceAt(state): 0 for logs, the DISTANCE value for anything with that property, else 7. */
    public static int leafDistance(BlockState s, java.util.function.IntSupplier original) {
        Holder h = (Holder) s;
        int e = epoch;
        int v = h.techperf$leafDist();
        int d;
        if ((v >>> 4) == e && (v & 8) != 0) {
            d = v & 7;
            if (Verify.ON) { int r = original.getAsInt(); Verify.check("tags.leafDist", r == d, s); return r; }
        } else {
            d = original.getAsInt();
            if (d < 0 || d > 7) return d;
            h.techperf$setLeafDist((e << 4) | 8 | d);
        }
        return d;
    }

    private static final int FENCES = 1, WALLS = 2, CLIMBABLE = 4, KNOWN = 8;

    /** Bit for tag, or 0 when the tag is not one of the remembered ones. */
    public static int bitOf(TagKey<Block> tag) {
        if (tag == BlockTags.FENCES) return FENCES;
        if (tag == BlockTags.WALLS) return WALLS;
        if (tag == BlockTags.CLIMBABLE) return CLIMBABLE;
        return 0;
    }

    /** BlockState.is(tag) for a remembered tag (bit from bitOf). */
    public static boolean is(BlockState s, int bit, TagKey<Block> tag) {
        Holder h = (Holder) s;
        int e = epoch;
        int v = h.techperf$tagBits();
        if ((v >>> 4) != e || (v & KNOWN) == 0) {
            int b = KNOWN;
            if (s.is(BlockTags.FENCES)) b |= FENCES;
            if (s.is(BlockTags.WALLS)) b |= WALLS;
            if (s.is(BlockTags.CLIMBABLE)) b |= CLIMBABLE;
            v = (e << 4) | b;
            h.techperf$setTagBits(v);
        }
        boolean r = (v & bit) != 0;
        if (Verify.ON) Verify.check("tags.stateBits", r == s.is(tag), s + " " + tag);
        return r;
    }
}
