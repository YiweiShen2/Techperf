// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import dev.techperf.mixin.push.EntityManagerAccessor;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Team;

/**
 * Level.getEntities(except, box, predicate) with crowded sections looked up through their SectionIndex. Same sections
 * in the same order, the same bounding-box test, entities within a section in vanilla's insertion order, the
 * predicate called on the same entities in the same order, dragon parts last: the result equals vanilla's.
 */
public final class SectionScan {
    private SectionScan() {}
    public static final int THRESHOLD = 24;
    private static final ThreadLocal<SectionIndex.Gather> GATHER = ThreadLocal.withInitial(SectionIndex.Gather::new);
    public static SectionIndex.Gather gatherScratch() { return GATHER.get(); }
    /** Kept for the verify log line. */
    public static long denseFallbacks;
    /** Moonrise replaces the vanilla entity section storage this index reads, so every user of it steps aside. */
    public static final boolean NO_VANILLA_SECTIONS = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("moonrise");

    /** True if the calling thread may use the index of this level (it is the thread ticking it). */
    public static boolean usable(ServerLevel sl) {
        if (NO_VANILLA_SECTIONS) return false;
        return Thread.currentThread() == ((dev.techperf.dim.DimLevelThread) sl).techperf$thread();
    }

    public static EntitySectionStorage<Entity> storageOf(ServerLevel sl) { return storage(sl); }

    @SuppressWarnings("unchecked")
    private static EntitySectionStorage<Entity> storage(ServerLevel sl) {
        return ((EntityManagerAccessor<Entity>) (Object) ((ServerLevelEntityAccessor) sl).techperf$entityManager()).techperf$sectionStorage();
    }

    private static void verifyOrder(String what, IndexedSection is, AABB box, SectionIndex.Gather g, Entity except) {
        ArrayList<Entity> ref = new ArrayList<>();
        for (Object o : is.techperf$storage()) { Entity e = (Entity) o; if (e.getBoundingBox().intersects(box)) ref.add(e); }
        boolean same = ref.size() == g.n;
        for (int k = 0; same && k < g.n; k++) same = ref.get(k) == entityAt(is.techperf$sectionIndex(), g, k);
        Verify.check(what, same, "except=" + except + " ref=" + ref.size() + " fast=" + g.n);
    }

    private static Entity entityAt(SectionIndex idx, SectionIndex.Gather g, int k) {
        int l = g.loc[(int) (g.keys[k] & 0xFFFFF)];
        return idx.cell(l >>> 16).ents[l & 0xFFFF];
    }

    public static List<Entity> getEntities(ServerLevel sl, Entity except, AABB box, Predicate<? super Entity> pred, String what) {
        List<Entity> out = new ArrayList<>();
        storage(sl).forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(THRESHOLD)) {
                SectionIndex.Gather g = GATHER.get();
                SectionIndex idx = is.techperf$sectionIndex();
                idx.gather(box, g);
                if (Verify.ON) verifyOrder(what, is, box, g, except);
                for (int k = 0, n = g.n; k < n; k++) {
                    Entity e = entityAt(idx, g, k);
                    if (e != except && pred.test(e)) out.add(e);
                }
            } else {
                for (Object o : is.techperf$storage()) {
                    Entity e = (Entity) o;
                    if (e.getBoundingBox().intersects(box) && e != except && pred.test(e)) out.add(e);
                }
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        for (EnderDragonPart part : sl.dragonParts()) {
            if (part != except && part.parentMob != except && pred.test(part) && box.intersects(part.getBoundingBox())) out.add(part);
        }
        return out;
    }

    /** Item lists at least this long are looked up through the index when merging. */
    private static final int ITEM_THRESHOLD = 32;
    public static long itemLookups;

    /**
     * Level.getEntitiesOfClass(ItemEntity.class, box, predicate): the same sections in the same order, and in each one
     * the dropped items in insertion order (the order of vanilla's per-class list), box test first, then the predicate.
     */
    public static List<ItemEntity> getItems(ServerLevel sl, AABB box, Predicate<? super ItemEntity> pred) {
        List<ItemEntity> out = new ArrayList<>();
        storage(sl).forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            @SuppressWarnings("unchecked")
            java.util.Collection<ItemEntity> items = ((net.minecraft.util.ClassInstanceMultiMap<Entity>) is.techperf$storage()).find(ItemEntity.class);
            if (items.size() >= ITEM_THRESHOLD && is.techperf$ensureIndex(THRESHOLD)) {
                itemLookups++;
                SectionIndex.Gather g = GATHER.get();
                SectionIndex idx = is.techperf$sectionIndex();
                idx.gatherNonLiving(box, g);
                for (int k = 0, n = g.n; k < n; k++)
                    if (entityAt(idx, g, k) instanceof ItemEntity e && pred.test(e)) out.add(e);
            } else {
                for (ItemEntity e : items) if (e.getBoundingBox().intersects(box) && pred.test(e)) out.add(e);
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        return out;
    }

    /**
     * Level.getEntities(cart, box) without the minecarts at the cart's own spot (see {@link CartStack}): the same
     * sections, the same order, dragon parts last.
     */
    public static List<Entity> getForCart(ServerLevel sl, Entity cart, AABB box) {
        List<Entity> out = new ArrayList<>();
        double x = cart.getX(), z = cart.getZ();
        storage(sl).forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(THRESHOLD)) {
                SectionIndex.Gather g = GATHER.get();
                SectionIndex idx = is.techperf$sectionIndex();
                idx.gatherForCart(box, g, x, z);
                for (int k = 0, n = g.n; k < n; k++) {
                    Entity e = entityAt(idx, g, k);
                    if (e != cart && !e.isSpectator()) out.add(e);
                }
            } else {
                for (Object o : is.techperf$storage()) {
                    Entity e = (Entity) o;
                    if (e != cart && e.getBoundingBox().intersects(box) && !e.isSpectator() && !CartStack.noPush(e, x, z)) out.add(e);
                }
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        for (EnderDragonPart part : sl.dragonParts()) {
            if (part != cart && part.parentMob != cart && !part.isSpectator() && box.intersects(part.getBoundingBox())) out.add(part);
        }
        return out;
    }

    @SuppressWarnings("unchecked")
    private static java.util.Collection<ItemEntity> itemsOf(IndexedSection is) {
        return ((net.minecraft.util.ClassInstanceMultiMap<Entity>) is.techperf$storage()).find(ItemEntity.class);
    }

    public static boolean crowdedWithItems(net.minecraft.world.level.entity.EntitySection<Entity> section) {
        IndexedSection is = (IndexedSection) section;
        return itemsOf(is).size() >= ITEM_THRESHOLD && is.techperf$ensureIndex(THRESHOLD);
    }

    /** Adds the section's living dropped items that touch the box, in insertion order. */
    public static void addLiveItems(net.minecraft.world.level.entity.EntitySection<Entity> section, AABB box, List<Entity> out) {
        IndexedSection is = (IndexedSection) section;
        if (crowdedWithItems(section)) {
            itemLookups++;
            SectionIndex.Gather g = GATHER.get();
            SectionIndex idx = is.techperf$sectionIndex();
            idx.gatherNonLiving(box, g);
            for (int k = 0, n = g.n; k < n; k++)
                if (entityAt(idx, g, k) instanceof ItemEntity e && e.isAlive()) out.add(e);
        } else {
            for (ItemEntity e : itemsOf(is)) if (e.isAlive() && e.getBoundingBox().intersects(box)) out.add(e);
        }
    }

    /**
     * The entities of getEntities(except, box, e -> true) whose box also touches {@code path}, in the same order. The
     * sections are still chosen from {@code box}, so entities much larger than their section's margin are found or
     * missed exactly as there.
     */
    public static List<Entity> getAlongPath(ServerLevel sl, Entity except, AABB box, AABB path) {
        List<Entity> out = new ArrayList<>(4);
        storage(sl).forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(THRESHOLD)) {
                SectionIndex.Gather g = GATHER.get();
                SectionIndex idx = is.techperf$sectionIndex();
                idx.gather(path, g);
                if (Verify.ON) verifyOrder("projectile.pathHits", is, path, g, except);
                for (int k = 0, n = g.n; k < n; k++) {
                    Entity e = entityAt(idx, g, k);
                    if (e != except && e.getBoundingBox().intersects(box)) out.add(e);
                }
            } else {
                for (Object o : is.techperf$storage()) {
                    Entity e = (Entity) o;
                    AABB bb = e.getBoundingBox();
                    if (bb.intersects(path) && bb.intersects(box) && e != except) out.add(e);
                }
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        for (EnderDragonPart part : sl.dragonParts()) {
            if (part != except && part.parentMob != except && box.intersects(part.getBoundingBox())) out.add(part);
        }
        return out;
    }

    /**
     * Verify mode: runs {@code probe} (vanilla filter calls on the entities touching {@code box}) and then puts back
     * each living entity's lastClimbablePos object and climb memo word, so the probe does not change the SYNCED state
     * that the non-verify run would have.
     */
    public static void undoClimbProbe(ServerLevel sl, Entity except, AABB box, Runnable probe) {
        List<Entity> all = getEntities(sl, except, box, e -> e instanceof LivingEntity, "push.probeList");
        Object[] f = new Object[all.size()]; long[] wd = new long[all.size()];
        for (int i = 0; i < f.length; i++) { f[i] = ((LivingEntity) all.get(i)).getLastClimbablePos(); wd[i] = word(all.get(i)); }
        probe.run();
        for (int i = 0; i < f.length; i++) {
            @SuppressWarnings("unchecked") java.util.Optional<net.minecraft.core.BlockPos> o = (java.util.Optional<net.minecraft.core.BlockPos>) f[i];
            ((dev.techperf.mixin.push.LivingClimbAccessor) all.get(i)).techperf$setLastClimbablePos(o);
            if (wd[i] != Long.MIN_VALUE) setWord(all.get(i), wd[i]);
        }
    }
    private static long word(Entity e) {
        IndexedEntity ie = (IndexedEntity) e; SectionIndex idx = ie.techperf$index();
        if (idx == null || !idx.active || ie.techperf$cell() < 0) return Long.MIN_VALUE;
        SectionIndex.Cell c = idx.cell(ie.techperf$cell()); int s = ie.techperf$slot();
        return c != null && s >= 0 && s < c.n && c.ents[s] == e ? c.d[(s << 3) + 7] : Long.MIN_VALUE;
    }
    private static void setWord(Entity e, long w) {
        IndexedEntity ie = (IndexedEntity) e; SectionIndex idx = ie.techperf$index();
        if (idx == null || !idx.active || ie.techperf$cell() < 0) return;
        SectionIndex.Cell c = idx.cell(ie.techperf$cell()); int s = ie.techperf$slot();
        if (c != null && s >= 0 && s < c.n && c.ents[s] == e) c.d[(s << 3) + 7] = w;
    }

    /** Scratch result of {@link #collectPushable}: the entities in vanilla's order and their x, z. */
    public static final class Buf {
        public Entity[] ents = new Entity[64];
        public double[] xz = new double[128];
        /** Known not to be sleeping (see {@link SectionIndex#AWAKE}). */
        public boolean[] awake = new boolean[64];
        public int n;
        void add(Entity e, double x, double z, boolean awake) {
            if (n == ents.length) { ents = java.util.Arrays.copyOf(ents, n * 2); xz = java.util.Arrays.copyOf(xz, n * 4); this.awake = java.util.Arrays.copyOf(this.awake, n * 2); }
            ents[n] = e; this.awake[n] = awake; xz[n << 1] = x; xz[(n << 1) + 1] = z; n++;
        }
        /** Leaves stale references in place (overwritten by the next use) to save the fill. */
        public void clear() { n = 0; }
    }
    private static final ThreadLocal<Buf> BUF = ThreadLocal.withInitial(Buf::new);
    public static Buf buf() { return BUF.get(); }

    /**
     * Level.getPushableEntities(pusher, box): getEntities with EntitySelector.pushableBy(pusher), where the predicate
     * is evaluated in vanilla's order (isSpectator, isPushable, then the team rules) and, for plain mobs in a crowded
     * section, isPushable() and getTeam() come from the {@link PushMemo}.
     */
    public static List<Entity> getPushable(ServerLevel sl, Entity pusher, AABB box) {
        Buf b = BUF.get();
        b.n = 0;
        collectPushable(sl, pusher, box, b);
        List<Entity> out = new ArrayList<>(b.n);
        for (int i = 0; i < b.n; i++) out.add(b.ents[i]);
        b.clear();
        return out;
    }

    private static final long AWAKE_MEMO = SectionIndex.ELIG | SectionIndex.PUSH | SectionIndex.AWAKE;

    /** Fills {@code out} (cleared by the caller) with the result of getPushable and each entity's x, z. */
    public static void collectPushable(ServerLevel sl, Entity pusher, AABB box, Buf out) {
        PlayerTeam team = pusher.getTeam();
        Team.CollisionRule rule = team == null ? Team.CollisionRule.ALWAYS : team.getCollisionRule();
        if (rule == Team.CollisionRule.NEVER) return;
        Predicate<? super Entity> ref = Verify.ON ? EntitySelector.pushableBy(pusher) : null;
        storage(sl).forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(THRESHOLD)) {
                SectionIndex.Gather g = GATHER.get();
                SectionIndex idx = is.techperf$sectionIndex();
                long floor = PushMemo.floor(idx);
                // Verify mode gathers everything, so the SYNCED claim of each skippable entry is checked below.
                idx.gather(box, g, PushMemo.ENABLED && !Verify.ON ? floor : 0L);
                // Verify mode: the skipping gather runs first; whatever passes the filter below must be in it, in the same order.
                ArrayList<Entity> skipping = null;
                int from = out.n;
                if (Verify.ON) {
                    if (PushMemo.ENABLED) {
                        idx.gather(box, g, floor);
                        skipping = new ArrayList<>(g.n);
                        for (int k = 0; k < g.n; k++) skipping.add(entityAt(idx, g, k));
                    }
                    idx.gather(box, g);
                    verifyOrder("push.sectionHits", is, box, g, pusher);
                }
                long[] keys = g.keys; int[] loc = g.loc;
                for (int k = 0, n = g.n; k < n; k++) {
                    int l = loc[(int) (keys[k] & 0xFFFFF)];
                    SectionIndex.Cell c = idx.cell(l >>> 16);
                    int s = l & 0xFFFF;
                    Entity e = c.ents[s];
                    if (e == pusher) continue;
                    long w = c.d[(s << 3) + 7];
                    boolean ok;
                    if ((w & SectionIndex.ELIG) != 0) {
                        if ((w >>> SectionIndex.STAMP_SHIFT) >= floor) {
                            PushMemo.hits++;
                            if ((w & SectionIndex.CLIMB) != 0) {
                                // Not pushable because it is on a climbable block: vanilla's onClimbable() would only
                                // write lastClimbablePos = Optional.of(blockPosition()), which the memo holds.
                                if (Verify.ON) {
                                    LivingEntity le = (LivingEntity) e;
                                    java.util.Optional<net.minecraft.core.BlockPos> before = le.getLastClimbablePos();
                                    if ((w & SectionIndex.SYNCED) != 0) Verify.check("push.climbSynced", before == c.team[s], e);
                                    boolean vt = ref.test(e);   // vanilla's call, which also writes the field itself
                                    Verify.check("push.climbMemo", !vt && c.team[s].equals(le.getLastClimbablePos()), e);
                                    // Undo the probe (an equal value, and its unsync), so verify runs keep the same SYNCED state.
                                    ((dev.techperf.mixin.push.LivingClimbAccessor) e).techperf$setLastClimbablePos(before);
                                    c.d[(s << 3) + 7] = w;
                                }
                                // Skip the store when the field already holds this memo's Optional (an earlier pusher
                                // wrote it and nothing has written the field since): same value, and no write barrier.
                                dev.techperf.mixin.push.LivingClimbAccessor la = (dev.techperf.mixin.push.LivingClimbAccessor) e;
                                Object memo = c.team[s];
                                if (la.techperf$getLastClimbablePos() != memo) la.techperf$setLastClimbablePos((java.util.Optional<net.minecraft.core.BlockPos>) memo);
                                c.d[(s << 3) + 7] = w | SectionIndex.SYNCED;
                                PushMemo.climbHits++;
                                continue;
                            }
                            // No team on either side: vanilla's team rules always allow the push.
                            ok = (w & SectionIndex.PUSH) != 0 && (team == null && (w & SectionIndex.NOTEAM) != 0 || teamOk(team, rule, (PlayerTeam) c.team[s]));
                            if (Verify.ON) Verify.check("push.memo", ok == ref.test(e), e);
                        } else {
                            ok = PushMemo.compute((LivingEntity) e, c, s) && teamOk(team, rule, (PlayerTeam) c.team[s]);
                        }
                    } else {
                        ok = test(e, team, rule);
                    }
                    if (ok) {
                        double x = c.xz[s << 1], z = c.xz[(s << 1) + 1];
                        if (Verify.ON) Verify.check("push.pos", x == e.getX() && z == e.getZ(), e);
                        out.add(e, x, z, (w & AWAKE_MEMO) == AWAKE_MEMO && (w >>> SectionIndex.STAMP_SHIFT) >= floor);
                    }
                }
                if (skipping != null) {
                    int at = from;
                    for (Entity e : skipping) if (at < out.n && out.ents[at] == e) at++;
                    Verify.check("push.skippingGather", at == out.n, pusher);
                }
            } else {
                for (Object o : is.techperf$storage()) {
                    Entity e = (Entity) o;
                    if (e.getBoundingBox().intersects(box) && e != pusher && test(e, team, rule)) out.add(e, e.getX(), e.getZ(), false);
                }
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        for (EnderDragonPart part : sl.dragonParts()) {
            if (part != pusher && part.parentMob != pusher && test(part, team, rule) && box.intersects(part.getBoundingBox())) out.add(part, part.getX(), part.getZ(), false);
        }
    }

    /** EntitySelector.pushableBy(pusher).test(e) on the server, in vanilla's call order. */
    private static boolean test(Entity e, PlayerTeam team, Team.CollisionRule rule) {
        if (e.isSpectator()) return false;
        if (!e.isPushable()) return false;
        return teamOk(team, rule, e.getTeam());
    }

    private static boolean teamOk(PlayerTeam team, Team.CollisionRule rule, PlayerTeam team2) {
        Team.CollisionRule rule2 = team2 == null ? Team.CollisionRule.ALWAYS : team2.getCollisionRule();
        if (rule2 == Team.CollisionRule.NEVER) return false;
        boolean allied = team != null && team.isAlliedTo(team2);
        return (rule == Team.CollisionRule.PUSH_OWN_TEAM || rule2 == Team.CollisionRule.PUSH_OWN_TEAM) && allied
            ? false
            : rule != Team.CollisionRule.PUSH_OTHER_TEAMS && rule2 != Team.CollisionRule.PUSH_OTHER_TEAMS || allied;
    }
}
