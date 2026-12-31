// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/**
 * 16x16 column grid over one entity section, keyed by each entity's bounding-box centre (clamped to the section).
 * Each cell keeps compact copies of its entities' bounding boxes and insertion numbers, so a lookup can test boxes and
 * restore vanilla's insertion order without touching the entity objects. It also holds the per-entity pushable memo
 * (see {@link PushMemo}). Callers still apply vanilla's exact bounding-box test (on the copies, which are updated on
 * every setBoundingBox) and sort by insertion order.
 */
public final class SectionIndex {
    /**
     * One grid cell. Per slot, 8 longs in {@code d} (one cache line): the bounding box as raw double bits
     * (minX, minY, minZ, maxX, maxY, maxZ), the insertion number, and the memo word
     * (epoch &lt;&lt; 3 | team is null &lt;&lt; 2 | eligible &lt;&lt; 1 | pushable; epoch 0 = unknown).
     */
    public static final class Cell {
        public Entity[] ents = new Entity[4];
        public long[] d = new long[32];
        public Object[] team = new Object[4];     // memo: getTeam() (only when pushable)
        /**
         * What the cramming gather reads first: the box's lowest y (rounded), or +Infinity for an entity that is known to
         * be unpushable until something calls {@link SectionIndex#invalidate} (a dead mob) or forever (a dropped item).
         */
        float[] low = new float[4];
        double tallest;                           // largest box height stored in this cell
        public double[] xz = new double[8];       // entity x, z (kept equal to getX()/getZ() by setPosRaw)
        public int n;
        /** Slots may be out of insertion order (sorted lazily by the next gather). */
        boolean dirty;

        void grow() {
            int c = ents.length * 2;
            ents = java.util.Arrays.copyOf(ents, c);
            d = java.util.Arrays.copyOf(d, c * 8);
            team = java.util.Arrays.copyOf(team, c);
            low = java.util.Arrays.copyOf(low, c);
            xz = java.util.Arrays.copyOf(xz, c * 2);
        }
    }
    public static final long ELIG = 2L, PUSH = 1L, NOTEAM = 4L, CLIMB = 8L;
    /** With PUSH: isSleeping() is false until the entity's sleeping position changes (which drops the memo). */
    public static final long AWAKE = 32L;
    /**
     * With CLIMB: the entity's lastClimbablePos field still holds the memo's Optional (a pusher wrote it, or it was
     * stored from the field, and nothing has written the field since). Cleared by every vanilla write of that field.
     */
    public static final long SYNCED = 16L;
    /** Memo stamps sit above the flag bits. */
    public static final int STAMP_SHIFT = 6;
    /** Skip memo'd, synced climbing mobs in the cramming gather. Off: -Dtechperf.noClimbSkip=true. */
    public static final boolean CLIMB_SKIP = !Boolean.getBoolean("techperf.noClimbSkip");
    private static final long SKIP_MASK = ELIG | CLIMB | SYNCED;
    /**
     * Leave mobs whose valid memo says "dead" and dropped items out of the cramming gather: vanilla's filter turns them
     * down without any side effect. Off: -Dtechperf.noUnpushableSkip=true.
     */
    public static final boolean DEAD_SKIP = !Boolean.getBoolean("techperf.noUnpushableSkip");
    /** ELIG without PUSH or CLIMB, with a valid stamp: a dead mob (see {@link PushMemo#compute}) or {@link #NEVER}. */
    private static final long KIND_MASK = ELIG | PUSH | CLIMB;
    /** Constant memo word of an entity that can never be pushed (a dropped item): its stamp is above every floor. */
    public static final long NEVER = (Long.MAX_VALUE >>> STAMP_SHIFT << STAMP_SHIFT) | ELIG;

    /** Without ELIG: a vanilla minecart. */
    public static final long CART = 32L;

    public final int baseX, baseZ;
    final Cell[] cells = new Cell[256];
    private double pad; // largest half width seen in this section
    public long nextSeq;
    public boolean active;
    /** Memos stamped below this are stale (a block in this section changed). See {@link PushMemo}. */
    public long memoFloor;

    public SectionIndex(int sectionX, int sectionZ) {
        this.baseX = sectionX << 4;
        this.baseZ = sectionZ << 4;
    }

    private static int clamp(int v) { return v < 0 ? 0 : (v > 15 ? 15 : v); }

    public int cellOf(AABB bb) {
        int cx = clamp((int) Math.floor((bb.minX + bb.maxX) * 0.5) - this.baseX);
        int cz = clamp((int) Math.floor((bb.minZ + bb.maxZ) * 0.5) - this.baseZ);
        return cx | (cz << 4);
    }

    private static void writeBox(Cell c, int s, AABB bb) {
        long[] d = c.d; int o = s << 3;
        d[o] = Double.doubleToRawLongBits(bb.minX); d[o + 1] = Double.doubleToRawLongBits(bb.minY); d[o + 2] = Double.doubleToRawLongBits(bb.minZ);
        d[o + 3] = Double.doubleToRawLongBits(bb.maxX); d[o + 4] = Double.doubleToRawLongBits(bb.maxY); d[o + 5] = Double.doubleToRawLongBits(bb.maxZ);
        if (c.low[s] != Float.POSITIVE_INFINITY) c.low[s] = (float) bb.minY;
        double h = bb.maxY - bb.minY;
        if (h > c.tallest) c.tallest = h;
    }

    private void addTo(int ci, Entity e, AABB bb) {
        Cell c = this.cells[ci];
        if (c == null) this.cells[ci] = c = new Cell();
        if (c.n == c.ents.length) c.grow();
        int s = c.n++;
        IndexedEntity ie = (IndexedEntity) e;
        if (s > 0 && c.d[((s - 1) << 3) + 6] > ie.techperf$seq()) c.dirty = true;
        c.ents[s] = e;
        c.low[s] = 0F;
        writeBox(c, s, bb);
        c.d[(s << 3) + 6] = ie.techperf$seq();
        c.d[(s << 3) + 7] = PushMemo.eligible(e) ? ELIG : DEAD_SKIP && PushMemo.neverPushable(e) ? NEVER : CartStack.isCart(e) ? CART : 0L;
        if (c.d[(s << 3) + 7] == NEVER) c.low[s] = Float.POSITIVE_INFINITY;
        c.team[s] = null;
        c.xz[s << 1] = e.getX(); c.xz[(s << 1) + 1] = e.getZ();
        ie.techperf$setCell(ci);
        ie.techperf$setSlot(s);
    }

    private void removeAt(Cell c, int s) {
        int last = --c.n;
        if (s != last) {
            c.dirty = true;
            Entity m = c.ents[last];
            c.ents[s] = m;
            System.arraycopy(c.d, last << 3, c.d, s << 3, 8);
            c.team[s] = c.team[last];
            c.low[s] = c.low[last];
            c.xz[s << 1] = c.xz[last << 1]; c.xz[(s << 1) + 1] = c.xz[(last << 1) + 1];
            ((IndexedEntity) m).techperf$setSlot(s);
        }
        c.ents[last] = null;
        c.team[last] = null;
    }

    private void removeFrom(int ci, Entity e) {
        Cell c = ci >= 0 ? this.cells[ci] : null;
        if (c == null) return;
        int s = ((IndexedEntity) e).techperf$slot();
        if (s >= 0 && s < c.n && c.ents[s] == e) { removeAt(c, s); return; }
        for (int i = 0; i < c.n; i++) if (c.ents[i] == e) { removeAt(c, i); return; }
    }

    public void insert(Entity e) {
        AABB bb = e.getBoundingBox();
        double hw = Math.max(bb.maxX - bb.minX, bb.maxZ - bb.minZ) * 0.5;
        if (hw > this.pad) this.pad = hw;
        addTo(this.cellOf(bb), e, bb);
    }

    public void delete(Entity e) {
        removeFrom(((IndexedEntity) e).techperf$cell(), e);
        ((IndexedEntity) e).techperf$setCell(-1);
        ((IndexedEntity) e).techperf$setSlot(-1);
    }

    public void moved(Entity e, AABB bb) {
        IndexedEntity ie = (IndexedEntity) e;
        double hw = Math.max(bb.maxX - bb.minX, bb.maxZ - bb.minZ) * 0.5;
        if (hw > this.pad) this.pad = hw;
        int ci = this.cellOf(bb);
        int old = ie.techperf$cell();
        if (ci == old) {
            Cell c = this.cells[ci];
            int s = ie.techperf$slot();
            if (c != null && s >= 0 && s < c.n && c.ents[s] == e) { writeBox(c, s, bb); return; }
        }
        removeFrom(old, e);
        addTo(ci, e, bb);
    }

    /** Forget the pushable memo of this entity. */
    public void invalidate(IndexedEntity ie) {
        int ci = ie.techperf$cell();
        if (ci < 0) return;
        Cell c = this.cells[ci];
        int s = ie.techperf$slot();
        if (c != null && s >= 0 && s < c.n && c.d[(s << 3) + 7] != NEVER) {
            c.d[(s << 3) + 7] &= (c.d[(s << 3) + 7] & ELIG) != 0 ? ELIG : CART;
            if (c.low[s] == Float.POSITIVE_INFINITY) c.low[s] = (float) Double.longBitsToDouble(c.d[(s << 3) + 1]);
        }
    }

    /** Vanilla is writing this entity's lastClimbablePos: the climb memo's Optional is no longer the field's value. */
    public void unsync(IndexedEntity ie) {
        int ci = ie.techperf$cell();
        if (ci < 0) return;
        Cell c = this.cells[ci];
        int s = ie.techperf$slot();
        if (c != null && s >= 0 && s < c.n) c.d[(s << 3) + 7] &= ~SYNCED;
    }

    /** setPosRaw moved this entity: refresh its stored x, z. */
    public void position(IndexedEntity ie, double x, double z) {
        int ci = ie.techperf$cell();
        if (ci < 0) return;
        Cell c = this.cells[ci];
        int s = ie.techperf$slot();
        if (c != null && s >= 0 && s < c.n && c.ents[s] == ie) { c.xz[s << 1] = x; c.xz[(s << 1) + 1] = z; }
    }

    /** Adds every indexed entity whose box may intersect {@code box} (superset, unordered). */
    public void candidates(AABB box, java.util.ArrayList<Entity> out) {
        int x0 = clamp((int) Math.floor(box.minX - this.pad) - this.baseX);
        int x1 = clamp((int) Math.floor(box.maxX + this.pad) - this.baseX);
        int z0 = clamp((int) Math.floor(box.minZ - this.pad) - this.baseZ);
        int z1 = clamp((int) Math.floor(box.maxZ + this.pad) - this.baseZ);
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                Cell c = this.cells[x | (z << 4)];
                if (c == null) continue;
                for (int i = 0; i < c.n; i++) out.add(c.ents[i]);
            }
        }
    }

    /** Thread-local scratch for {@link #gather}. */
    public static final class Gather {
        public long[] keys = new long[64];   // seq << 20 | position
        public int[] loc = new int[64];      // cell << 16 | slot
        public int n;
        void grow() {
            int c = keys.length * 2;
            keys = java.util.Arrays.copyOf(keys, c);
            loc = java.util.Arrays.copyOf(loc, c);
        }
    }

    public Cell cell(int ci) { return this.cells[ci]; }

    public static long gCalls, gScanned, gHits, cellSorts, sortsSkipped, gClimbSkips;
    public static final boolean CELL_SORT = !Boolean.getBoolean("techperf.noCellSort");
    private long[] sortKeys = new long[16];

    /** Puts a cell's slots back in insertion (seq) order, so a gather from one cell needs no sort. */
    private void sortCell(Cell c) {
        int n = c.n;
        c.dirty = false;
        if (n < 2) return;
        cellSorts++;
        if (this.sortKeys.length < n) this.sortKeys = new long[Math.max(n, this.sortKeys.length * 2)];
        long[] k = this.sortKeys;
        for (int i = 0; i < n; i++) k[i] = (c.d[(i << 3) + 6] << 20) | i;
        java.util.Arrays.sort(k, 0, n);
        // Apply the order in place, one permutation cycle at a time (slot j takes the entry now in slot k[j] & 0xFFFFF),
        // instead of copying into four new arrays on every sort. k[j] is set to -1 once slot j is final.
        Entity[] ents = c.ents; long[] d = c.d; Object[] team = c.team; float[] low = c.low; double[] xz = c.xz; long[] t = this.sortTmp;
        for (int s = 0; s < n; s++) {
            if (k[s] < 0) continue;
            int src = (int) (k[s] & 0xFFFFF);
            if (src == s) { k[s] = -1; continue; }
            Entity te = ents[s]; Object tt = team[s]; float tl = low[s]; double tx = xz[s << 1], tz = xz[(s << 1) + 1];
            System.arraycopy(d, s << 3, t, 0, 8);
            int cur = s;
            while (src != s) {
                ents[cur] = ents[src]; team[cur] = team[src]; low[cur] = low[src];
                xz[cur << 1] = xz[src << 1]; xz[(cur << 1) + 1] = xz[(src << 1) + 1];
                System.arraycopy(d, src << 3, d, cur << 3, 8);
                ((IndexedEntity) ents[cur]).techperf$setSlot(cur);
                k[cur] = -1;
                cur = src;
                src = (int) (k[cur] & 0xFFFFF);
            }
            ents[cur] = te; team[cur] = tt; low[cur] = tl; xz[cur << 1] = tx; xz[(cur << 1) + 1] = tz;
            System.arraycopy(t, 0, d, cur << 3, 8);
            ((IndexedEntity) te).techperf$setSlot(cur);
            k[cur] = -1;
        }
    }
    private final long[] sortTmp = new long[8];

    /**
     * Collects the indexed entities whose (copied) bounding box intersects {@code box}, by vanilla's AABB.intersects
     * test, and sorts them into the section's insertion order. For the k-th: p = keys[k] & 0xFFFFF, loc[p] = cell
     * &lt;&lt; 16 | slot.
     */
    public void gather(AABB box, Gather g) { gather(box, g, 0L, false); }

    /** As {@link #gather(AABB, Gather)}, without the entries known to be living entities (for a dropped-item lookup). */
    public void gatherNonLiving(AABB box, Gather g) { gather(box, g, 0L, true); }


    /**
     * As {@link #gather(AABB, Gather)}, but with {@code climbFloor > 0} entries whose memo says "on a climbable, not
     * pushable, lastClimbablePos already written" (CLIMB and SYNCED, stamp at least climbFloor) are left out: for the
     * cramming lookup they add nothing to the result and vanilla's filter call on them would only rewrite an equal
     * value. Lithium leaves such mobs out of its pushable list in the same way.
     */
    public void gather(AABB box, Gather g, long climbFloor) { gather(box, g, climbFloor, false); }

    private void gather(AABB box, Gather g, long climbFloor, boolean nonLiving) {
        gCalls++;
        long minWord = climbFloor > 0 ? (climbFloor << STAMP_SHIFT) : Long.MAX_VALUE;
        int x0 = clamp((int) Math.floor(box.minX - this.pad) - this.baseX);
        int x1 = clamp((int) Math.floor(box.maxX + this.pad) - this.baseX);
        int z0 = clamp((int) Math.floor(box.minZ - this.pad) - this.baseZ);
        int z1 = clamp((int) Math.floor(box.maxZ + this.pad) - this.baseZ);
        double bx0 = box.minX, by0 = box.minY, bz0 = box.minZ, bx1 = box.maxX, by1 = box.maxY, bz1 = box.maxZ;
        int m = 0, runs = 0;
        boolean lowTest = DEAD_SKIP && climbFloor > 0;
        long[] keys = g.keys; int[] loc = g.loc;
        for (int z = z0; z <= z1; z++) {
            for (int x = x0; x <= x1; x++) {
                int ci = x | (z << 4);
                Cell c = this.cells[ci];
                if (c == null) continue;
                if (CELL_SORT && c.dirty) sortCell(c);
                long[] d = c.d;
                int n = c.n;
                gScanned += n;
                int m0 = m;
                float[] low = c.low;
                // The rounded test may only let too many through: widen it by more than float rounding can be off.
                double slack = 0.01 + 1.0E-6 * (Math.abs(by0) + Math.abs(by1) + c.tallest);
                double lowMax = lowTest ? by1 + slack : 0.0, lowMin = lowTest ? by0 - c.tallest - slack : 0.0;
                for (int i = 0; i < n; i++) {
                    if (lowTest) { double l = low[i]; if (!(l < lowMax && l > lowMin)) continue; }
                    int o = i << 3;
                    long w = d[o + 7];
                    if (w >= minWord) {
                        if ((w & SKIP_MASK) == SKIP_MASK) { if (CLIMB_SKIP) { gClimbSkips++; continue; } }
                        else if (DEAD_SKIP && (w & KIND_MASK) == ELIG) continue;
                    }
                    if (nonLiving && (w & ELIG) != 0 && w != NEVER) continue;
                    // AABB.intersects(minX, minY, minZ, maxX, maxY, maxZ) of the entity's box against `box`
                    if (Double.longBitsToDouble(d[o]) < bx1 && Double.longBitsToDouble(d[o + 3]) > bx0
                        && Double.longBitsToDouble(d[o + 1]) < by1 && Double.longBitsToDouble(d[o + 4]) > by0
                        && Double.longBitsToDouble(d[o + 2]) < bz1 && Double.longBitsToDouble(d[o + 5]) > bz0) {
                        if (m == keys.length) { g.grow(); keys = g.keys; loc = g.loc; }
                        keys[m] = (d[o + 6] << 20) | m;
                        loc[m] = (ci << 16) | i;
                        m++;
                    }
                }
                if (m > m0) runs++;
            }
        }
        g.n = m;
        gHits += m;
        // Each cell's hits are already in seq order when cells are kept sorted: only hits from several cells need it.
        if (m > 1) {
            if (CELL_SORT && runs == 1) sortsSkipped++;
            else java.util.Arrays.sort(keys, 0, m);
        }
    }

    /**
     * As {@link #gather(AABB, Gather)}, without the minecarts that stand less than 0.01 blocks from (x, z), where
     * vanilla's minecart push does nothing.
     */
    public void gatherForCart(AABB box, Gather g, double x, double z) {
        int x0 = clamp((int) Math.floor(box.minX - this.pad) - this.baseX), x1 = clamp((int) Math.floor(box.maxX + this.pad) - this.baseX);
        int z0 = clamp((int) Math.floor(box.minZ - this.pad) - this.baseZ), z1 = clamp((int) Math.floor(box.maxZ + this.pad) - this.baseZ);
        double bx0 = box.minX, by0 = box.minY, bz0 = box.minZ, bx1 = box.maxX, by1 = box.maxY, bz1 = box.maxZ;
        int m = 0;
        for (int cz = z0; cz <= z1; cz++) {
            for (int cx = x0; cx <= x1; cx++) {
                int ci = cx | (cz << 4);
                Cell c = this.cells[ci];
                if (c == null) continue;
                if (CELL_SORT && c.dirty) sortCell(c);
                long[] d = c.d; double[] xz = c.xz;
                for (int i = 0, n = c.n; i < n; i++) {
                    double dx = x - xz[i << 1], dz = z - xz[(i << 1) + 1];
                    int o = i << 3;
                    if (!(dx * dx + dz * dz >= CartStack.MIN_DIST) && (d[o + 7] & (ELIG | CART)) == CART) continue;
                    if (Double.longBitsToDouble(d[o]) < bx1 && Double.longBitsToDouble(d[o + 3]) > bx0
                        && Double.longBitsToDouble(d[o + 1]) < by1 && Double.longBitsToDouble(d[o + 4]) > by0
                        && Double.longBitsToDouble(d[o + 2]) < bz1 && Double.longBitsToDouble(d[o + 5]) > bz0) {
                        if (m == g.keys.length) g.grow();
                        g.keys[m] = (d[o + 6] << 20) | m;
                        g.loc[m] = (ci << 16) | i;
                        m++;
                    }
                }
            }
        }
        g.n = m;
        if (m > 1) java.util.Arrays.sort(g.keys, 0, m);
    }

    public void clear() {
        for (Cell c : this.cells) {
            if (c == null) continue;
            for (int i = 0; i < c.n; i++) {
                IndexedEntity ie = (IndexedEntity) c.ents[i];
                ie.techperf$setCell(-1);
                ie.techperf$setSlot(-1);
            }
        }
        java.util.Arrays.fill(this.cells, null);
        this.pad = 0;
        this.active = false;
    }
}
