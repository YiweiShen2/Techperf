// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import dev.techperf.mixin.collide.LevelChunkLoadedAccess;
import dev.techperf.tnt.BlockEpoch;
import dev.techperf.util.Verify;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A dropped item that lies still asks the same questions about the blocks around it every tick: am I stuck in a block,
 * am I in a fluid, does a block here do something to me. This remembers those blocks. While the item has not moved and
 * they are the same, the answers are "no" again. One check at the start of the item's tick covers all the questions.
 */
public final class RestItem {
    public static final boolean ON = FreeSpace.ON && CollideCache.ITEMS && !Boolean.getBoolean("techperf.noRestItem");
    public static long quiet, recorded;

    /** The item this tick: true when every block question has the remembered answer. */
    public interface Holder { boolean techperf$quiet(); RestItem techperf$restItem(); void techperf$dataChanged(); }

    /** Off: -Dtechperf.noItemSleep=true (then only the block questions are remembered). */
    public static final boolean SLEEP = !Boolean.getBoolean("techperf.noItemSleep");
    /** Below this sideways speed a move can't touch a wall in a way vanilla would notice, and doesn't change the position. */
    private static final double DUST = 5.0E-6;

    /** The result of the last full landing move: the same fall speed gives the same landing while the item is quiet. */
    private boolean landed;
    private long fallIn;
    private double fallOut;

    public static boolean dust(Vec3 v) { return Math.abs(v.x) < DUST && Math.abs(v.z) < DUST; }
    public boolean landsLikeBefore(Vec3 v) { return landed && Double.doubleToRawLongBits(v.y) == fallIn && dust(v); }
    public Vec3 landing(Vec3 v) { return v.x == 0.0 && v.z == 0.0 && fallOut == 0.0 && plus(v.x) && plus(v.z) && plus(fallOut) ? Vec3.ZERO : new Vec3(v.x, fallOut, v.z); }
    public void rememberLanding(Vec3 before, Vec3 after) {
        landed = dust(before) && same(before.x, after.x) && same(before.z, after.z);
        fallIn = Double.doubleToRawLongBits(before.y); fallOut = after.y;
    }
    public static boolean same(double a, double b) { return Double.doubleToRawLongBits(a) == Double.doubleToRawLongBits(b); }
    public static boolean same(Vec3 a, Vec3 b) { return a == b || same(a.x, b.x) && same(a.y, b.y) && same(a.z, b.z); }
    private static boolean plus(double zero) { return Double.doubleToRawLongBits(zero) == 0L; }

    /** The few fall speeds a lying item cycles through (gravity adds up for four ticks, then it lands again). */
    private static final Vec3[] FALL = new Vec3[8];
    static { Vec3 v = Vec3.ZERO; for (int i = 0; i < FALL.length; i++) FALL[i] = v = v.add(0.0, -0.04, 0.0); }
    public static Vec3 fall(Vec3 v, double gravity) {
        if (gravity == 0.04 && v.x == 0.0 && v.z == 0.0) {
            if (v.y == 0.0) return FALL[0];
            for (int i = 0; i < 7; i++) if (FALL[i].y == v.y) return FALL[i + 1];
        }
        return v.add(0.0, -gravity, 0.0);
    }

    private boolean valid;
    /** The block it lies on, as found during a quiet tick; null until then. */
    private Optional<BlockPos> support;
    private int wait, backoff;
    private ServerLevel level;
    private Vec3 position;
    private AABB box;
    private int epoch;
    private int x0, y0, z0, x1, y1, z1, nChunks, nSections;
    private LevelChunk[] chunks;
    private LevelChunkSection[] sections;
    private int[] versions;
    private BlockState[] states;

    /** True: nothing the item asks its blocks about has changed since {@link #record}. */
    public boolean holds(ItemEntity e) {
        Vec3 p = e.position();
        if (p != position) { valid = false; position = p; wait = 1; backoff = 0; return false; }
        if (!valid || e.level() != level) return false;
        AABB b = e.getBoundingBox();
        if (b != box) {
            if (!b.equals(box)) { valid = false; return false; }
            box = b;
        }
        int now = BlockEpoch.get();
        if (now != epoch) {
            if (!sameBlocks()) { valid = false; return false; }
            epoch = now;
        }
        if (nChunks > 1) {
            int ox = e.getBlockX() >> 4, oz = e.getBlockZ() >> 4;
            for (int i = 0; i < nChunks; i++) {
                var c = chunks[i].getPos();
                if ((c.x() != ox || c.z() != oz) && level.getChunkForCollisions(c.x(), c.z()) != chunks[i]) { valid = false; return false; }
            }
        }
        // a boat, shulker or the border can come close without any block changing: then this tick asks the normal way
        if (!FreeSpace.clearOfOthers(level, e, b)) return false;
        quiet++;
        return true;
    }

    /** What {@link #holds} says about the blocks, for a sleeping item: no block near it has changed. */
    public boolean blocksHold(int now) {
        if (!valid) return false;
        if (now != epoch) { if (!sameBlocks()) return false; epoch = now; }
        return true;
    }
    public int epoch() { return epoch; }

    /** Speed after the whole landing tick: the landing, then friction. */
    private boolean settled;
    private double drag;
    private Vec3 still;
    public void forgetSettled() { settled = false; }
    public boolean settled() { return settled && landed; }
    public void rememberSettled(Vec3 fall, Vec3 after, double drag) {
        settled = landed && dust(fall) && same(fall.x * drag, after.x) && same(fall.z * drag, after.z);
        this.drag = drag;
        still = after.y == 0.0 && plus(after.y) ? Vec3.ZERO : new Vec3(0.0, after.y, 0.0);
    }
    /** @param drop leave out the last bit of sideways speed, too small to ever move the item (fast mode) */
    public Vec3 settle(Vec3 fall, boolean drop) {
        return drop || fall.x == 0.0 && fall.z == 0.0 && plus(fall.x * drag) && plus(fall.z * drag) ? still : new Vec3(fall.x * drag, still.y, fall.z * drag);
    }

    /** Level.findSupportingBlock for a quiet item. */
    public Optional<BlockPos> support(ItemEntity e, Supplier<Optional<BlockPos>> original) {
        Optional<BlockPos> known = support;
        if (e.position() != position || !valid) return original.get();
        if (known == null) return support = original.get();
        if (Verify.ON) Verify.check("restItem.support", original.get().equals(known), e);
        return known;
    }

    private boolean sameBlocks() {
        for (int i = 0; i < nSections; i++) {
            int v = ((SectionVersion) sections[i]).techperf$version();
            if (v == versions[i]) continue;
            if (!compare()) return false;
            for (int k = 0; k < nSections; k++) versions[k] = ((SectionVersion) sections[k]).techperf$version();
            return true;
        }
        return true;
    }

    private boolean compare() {
        int n = 0, s = 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                LevelChunkSection sec = sections[s++];
                for (int y = Math.max(y0, sy << 4), ye = Math.min(y1, (sy << 4) + 15); y <= ye; y++)
                    for (int z = Math.max(z0, cz << 4), ze = Math.min(z1, (cz << 4) + 15); z <= ze; z++)
                        for (int x = Math.max(x0, cx << 4), xe = Math.min(x1, (cx << 4) + 15); x <= xe; x++)
                            if (sec.getBlockState(x & 15, y & 15, z & 15) != states[n++]) return false;
            }
        return true;
    }

    /** Verification: the real fluid check found nothing either. */
    public static boolean checkDry(net.minecraft.world.entity.Entity e, boolean real, java.util.List<?> trackers) {
        Verify.check("restItem.dry", !real && trackers.isEmpty(), e);
        return real;
    }

    private static final ClassValue<Boolean> PLAIN_FLOOR = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) { return InertBlocks.declarer(c, "stepOn", 4) == Block.class; }
    };

    /** After a normal tick that left the item where it was, with nothing going on. The caller checked the item itself. */
    public void record(ItemEntity e, ServerLevel level) {
        if (wait > 0) { wait--; return; }
        if (read(e, level)) { valid = true; recorded++; backoff = 0; }
        else { valid = false; backoff = Math.min(backoff * 2 + 1, 63); wait = backoff; }
    }

    private boolean read(ItemEntity e, ServerLevel level) {
        AABB b = e.getBoundingBox();
        this.level = level; box = b; support = null; landed = false; settled = false; epoch = BlockEpoch.get();
        // the blocks the item touches, and one more on each side for shapes that reach out of their block
        int ix0 = Mth.floor(b.minX - 1.0E-6), iy0 = Mth.floor(b.minY - 1.0E-6), iz0 = Mth.floor(b.minZ - 1.0E-6);
        int ix1 = Mth.floor(b.maxX + 1.0E-6), iy1 = Mth.floor(b.maxY + 1.0E-6), iz1 = Mth.floor(b.maxZ + 1.0E-6);
        x0 = ix0 - 1; y0 = iy0 - 1; z0 = iz0 - 1; x1 = ix1 + 1; y1 = iy1 + 1; z1 = iz1 + 1;
        int volume = (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1);
        if (volume > 80 || y0 < level.getMinY() || y1 > level.getMaxY()) return false;
        if (!FreeSpace.allInert(level, b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ)) return false;
        nChunks = ((x1 >> 4) - (x0 >> 4) + 1) * ((z1 >> 4) - (z0 >> 4) + 1);
        nSections = nChunks * ((y1 >> 4) - (y0 >> 4) + 1);
        if (chunks == null || chunks.length < nChunks) chunks = new LevelChunk[nChunks];
        if (sections == null || sections.length < nSections) { sections = new LevelChunkSection[nSections]; versions = new int[nSections]; }
        if (states == null || states.length < volume) states = new BlockState[volume];
        int n = 0, s = 0, c = 0;
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) {
            if (!(level.getChunkForCollisions(cx, cz) instanceof LevelChunk chunk) || !((LevelChunkLoadedAccess) chunk).techperf$loaded()) return false;
            chunks[c++] = chunk;
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++) {
                LevelChunkSection sec = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                sections[s] = sec; versions[s++] = ((SectionVersion) sec).techperf$version();
                for (int y = Math.max(y0, sy << 4), ye = Math.min(y1, (sy << 4) + 15); y <= ye; y++)
                    for (int z = Math.max(z0, cz << 4), ze = Math.min(z1, (cz << 4) + 15); z <= ze; z++)
                        for (int x = Math.max(x0, cx << 4), xe = Math.min(x1, (cx << 4) + 15); x <= xe; x++) {
                            BlockState bs = sec.getBlockState(x & 15, y & 15, z & 15);
                            if (!bs.isAir() && (!CollideCache.staticShape(bs, false, false) || !PLAIN_FLOOR.get(bs.getBlock().getClass()))) return false;
                            // a fluid next to the item can't touch it; inside the item's own blocks allInert ruled it out
                            states[n++] = bs;
                        }
            }
        }
        return true;
    }
}
