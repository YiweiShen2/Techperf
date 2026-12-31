// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.scores.PlayerTeam;

/**
 * Memo of LivingEntity.isPushable() and getTeam() for the cramming lookup, kept in the SectionIndex next to the
 * entity's box so a pusher can test a crowd without loading every neighbour from memory.
 * <p>
 * For a plain mob (no override of isPushable, isAlive, isSpectator, onClimbable, isFallFlying, getHealth, getTeam,
 * getScoreboardName or getInBlockState below LivingEntity, not a player) isPushable() depends only on: removed, health,
 * the shared fall-flying flag, and the cached inBlockState (vanilla itself caches it until baseTick or a block-position
 * change). getTeam() depends only on the UUID string and the scoreboard's team membership. The memo is dropped when any
 * of those changes: baseTick and setPosRaw (where vanilla clears inBlockState), setRemoved, unsetRemoved, setUUID, any
 * SynchedEntityData.set (health and flags), any team membership change, and (without KEEP) every server tick; with KEEP, block changes in the section. It is only stored when
 * the answer cannot depend on anything else: never when the mob is on a climbable (onClimbable writes
 * lastClimbablePos, so vanilla's call is kept) or standing in a trapdoor (that reads the block below live).
 * Off: -Dtechperf.noPushMemo=true.
 */
public final class PushMemo {
    private PushMemo() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noPushMemo");
    /**
     * Keep memos across ticks: instead of dropping every memo each tick and at each mob's baseTick (where vanilla
     * re-reads inBlockState), drop a section's memos when a block in that section changes, and only store a memo when
     * the mob's cached inBlockState equals the live block. Off: -Dtechperf.noMemoKeep=true (old per-tick behaviour).
     */
    public static final boolean KEEP = ENABLED && !Boolean.getBoolean("techperf.noMemoKeep");
    /** Stamps and floors come from this counter. A memo is valid when its stamp is at least both floors. */
    private static final java.util.concurrent.atomic.AtomicLong COUNTER = new java.util.concurrent.atomic.AtomicLong(1);
    /** Global floor: raised on every team membership change (and every tick without KEEP). */
    public static volatile long globalFloor = 1;
    public static long hits, misses, blockDrops, climbHits, climbStores;
    /**
     * Also memo "not pushable because it is on a climbable" (vines, ladders, scaffolding...): a hit writes the same
     * lastClimbablePos vanilla's onClimbable() writes, without the block and tag lookups. Off: -Dtechperf.noClimbMemo=true.
     */
    public static final boolean CLIMB = ENABLED && !Boolean.getBoolean("techperf.noClimbMemo");

    public static void bump() { globalFloor = COUNTER.incrementAndGet(); }

    /** Lowest valid stamp for memos in this section. */
    public static long floor(SectionIndex idx) { long g = globalFloor, f = idx.memoFloor; return g > f ? g : f; }

    /** A block changed at pos: memos of mobs in that entity section may depend on it. */
    public static void blockChanged(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        if (!KEEP || !(level instanceof net.minecraft.server.level.ServerLevel sl)) return;
        if (!SectionScan.usable(sl)) { bump(); return; }
        net.minecraft.world.level.entity.EntitySection<Entity> sec = SectionScan.storageOf(sl).getSection(net.minecraft.core.SectionPos.asLong(pos));
        if (sec == null) return;
        SectionIndex idx = ((IndexedSection) sec).techperf$sectionIndex();
        if (idx != null && idx.active) { idx.memoFloor = COUNTER.incrementAndGet(); blockDrops++; }
    }

    private static final Set<String> NAMES = new HashSet<>();
    static {
        // 26.x runs with Mojang names.
        for (String n : new String[]{"isPushable", "isAlive", "isSpectator", "onClimbable", "isFallFlying", "getHealth", "getTeam", "getScoreboardName", "getInBlockState"}) NAMES.add(n);
    }
    private static final ClassValue<Boolean> ELIGIBLE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            if (!LivingEntity.class.isAssignableFrom(c) || Player.class.isAssignableFrom(c)) return false;
            for (Class<?> k = c; k != LivingEntity.class; k = k.getSuperclass())
                for (Method mt : k.getDeclaredMethods())
                    if (mt.getParameterCount() == 0 && NAMES.contains(mt.getName())) return false;
            return true;
        }
    };

    public static boolean eligible(Entity e) { return ENABLED && ELIGIBLE.get(e.getClass()); }

    private static final ClassValue<Boolean> PLAIN_SLEEP = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            for (Class<?> k = c; k != LivingEntity.class; k = k.getSuperclass())
                for (Method mt : k.getDeclaredMethods())
                    if (mt.getParameterCount() == 0 && (mt.getName().equals("isSleeping") || mt.getName().equals("getSleepingPos"))) return false;
            return true;
        }
    };
    /** isSleeping() is LivingEntity's own: it only reads the synched sleeping position. */
    static boolean plainSleep(LivingEntity e) { return PLAIN_SLEEP.get(e.getClass()); }

    /** Dropped items whose isPushable() and isSpectator() are Entity's own, which only return false. */
    private static final ClassValue<Boolean> NEVER = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            if (!net.minecraft.world.entity.item.ItemEntity.class.isAssignableFrom(c)) return false;
            for (Class<?> k = c; k != Entity.class; k = k.getSuperclass())
                for (Method mt : k.getDeclaredMethods())
                    if (mt.getParameterCount() == 0 && (mt.getName().equals("isPushable") || mt.getName().equals("isSpectator"))) return false;
            return true;
        }
    };

    public static boolean neverPushable(Entity e) { return ENABLED && NEVER.get(e.getClass()); }

    /** Drops the memo of {@code e} if it is in an active section index. */
    public static void invalidate(Entity e) {
        IndexedEntity ie = (IndexedEntity) e;
        SectionIndex idx = ie.techperf$index();
        if (idx != null && idx.active) idx.invalidate(ie);
    }

    /**
     * Vanilla's isPushable() for an eligible mob, stored in the memo when allowed. Returns the value; the team is
     * stored in c.team[s] (or null).
     */
    static boolean compute(LivingEntity e, SectionIndex.Cell c, int s) {
        misses++;
        long stamp = COUNTER.get();   // read first: any change during the call raises a floor above it
        boolean p = e.isPushable();
        boolean store;
        PlayerTeam team = null;
        if (p) {
            // onClimbable has just filled vanilla's inBlockState cache, so this read has no side effect.
            BlockState st = e.getInBlockState();
            store = !(st.getBlock() instanceof TrapDoorBlock);
            // With KEEP the memo outlives vanilla's cache: only store it when the cache matches the world, so the
            // value is also what vanilla gets after its next re-read (until a block change in the section).
            if (store && KEEP) store = st == e.level().getBlockState(e.blockPosition());
            team = e.getTeam();
        } else {
            store = !e.isAlive();   // dead: stays unpushable until removed
            if (!store && CLIMB && !e.isSpectator()) {
                // Alive and not pushable: on a climbable. The only side effect of vanilla's onClimbable() here is
                // lastClimbablePos = Optional.of(blockPosition()); keep that Optional so a memo hit can write it.
                // Only through the CLIMBABLE tag (a trapdoor ladder reads the block below live), and with KEEP only
                // when the cached inBlockState is the live block (block changes in the section drop the memo; a
                // block-position change, health or fall-flying change drops it too).
                BlockState st = e.getInBlockState();
                net.minecraft.core.BlockPos bp = e.blockPosition();
                if (st.is(net.minecraft.tags.BlockTags.CLIMBABLE) && !(st.getBlock() instanceof TrapDoorBlock)
                        && (!KEEP || st == e.level().getBlockState(bp))) {
                    java.util.Optional<net.minecraft.core.BlockPos> last = e.getLastClimbablePos();
                    if (last.isPresent() && last.get().equals(bp)) {
                        c.team[s] = last;
                        c.d[(s << 3) + 7] = (stamp << SectionIndex.STAMP_SHIFT) | SectionIndex.ELIG | SectionIndex.CLIMB | SectionIndex.SYNCED;   // memo holds the field's own Optional
                        climbStores++;
                        return false;
                    }
                }
            }
        }
        c.team[s] = team;
        int o = (s << 3) + 7;
        // Dead: false whatever the blocks, chunk state or team, until its health or removal changes (which invalidates).
        if (store && !p && SectionIndex.DEAD_SKIP) c.low[s] = Float.POSITIVE_INFINITY;
        c.d[o] = store ? (stamp << SectionIndex.STAMP_SHIFT) | SectionIndex.ELIG | (p ? SectionIndex.PUSH | (plainSleep(e) && !e.isSleeping() ? SectionIndex.AWAKE : 0L) : 0L) | (team == null ? SectionIndex.NOTEAM : 0L) : SectionIndex.ELIG;
        return p;
    }
}
