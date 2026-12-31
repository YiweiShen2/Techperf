// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import dev.techperf.util.Verify;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;
import dev.techperf.mixin.push.EntityManagerAccessor;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.util.Continuation;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.Vec3;

/**
 * LivingEntity.pushEntities for mobs stacked on the exact same spot (golems or other mobs in a 1x1 cell).
 * <p>
 * Vanilla builds the list of pushable entities touching the mob (calling the team/spectator/isPushable filter on each),
 * draws a cramming random number only if that list has at least maxEntityCramming entries, then calls
 * {@code other.push(this)} on each. Entity.push(Entity) does nothing at all when the horizontal offset between the two
 * is below 0.01 (Mth.absMax(dx, dz) &lt; 0.01F). So when every entity touching the mob's box (before filtering):
 * <ul>
 *   <li>uses the vanilla Entity.push(Entity) or LivingEntity.push(Entity) (not a boat, minecart, shulker, slime, ... override),</li>
 *   <li>is closer than that 0.01 threshold,</li>
 *   <li>and there are fewer of them than maxEntityCramming (so even if all passed the filter, no random number is drawn),</li>
 * </ul>
 * and the mob itself uses the vanilla LivingEntity.doPush, the whole call is a no-op in vanilla and is skipped.
 * The filter has no side effects (neighbours in climbable blocks or trapdoors, where onClimbable writes lastClimbablePos, rule the skip out). No dragon parts may be in the level. Off: -Dtechperf.noStackedPushSkip=true.
 */
public final class StackedPushSkip {
    private StackedPushSkip() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noStackedPushSkip");
    public static long skips;

    private static final String PUSH, DO_PUSH;
    static {

        PUSH = "push";
        DO_PUSH = "doPush";
    }
    private static final ClassValue<Boolean> PUSH_VANILLA = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> k) { return !declaredBelow(k, LivingEntity.class.isAssignableFrom(k) ? LivingEntity.class : Entity.class, PUSH); }
    };
    private static final ClassValue<Boolean> DOPUSH_VANILLA = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> k) { return !declaredBelow(k, LivingEntity.class, DO_PUSH); }
    };

    private static boolean declaredBelow(Class<?> c, Class<?> top, String name) {
        for (Class<?> k = c; k != null && k != top; k = k.getSuperclass())
            for (Method m : k.getDeclaredMethods())
                if (m.getName().equals(name) && m.getParameterCount() == 1 && m.getParameterTypes()[0] == Entity.class) return true;
        return false;
    }
    // LivingEntity.push(Entity) only adds "not sleeping" before Entity.push(Entity), so it is a no-op in the same case.
    private static boolean pushVanilla(Class<?> c) { return PUSH_VANILLA.get(c); }
    private static boolean doPushVanilla(Class<?> c) { return DOPUSH_VANILLA.get(c); }

    /** True if vanilla pushEntities would do nothing for this mob this tick. */
    public static boolean noOp(LivingEntity self) {
        if (!(self.level() instanceof ServerLevel sl) || !SectionScan.usable(sl)) return false;
        if (!doPushVanilla(self.getClass())) return false;
        if (!sl.dragonParts().isEmpty()) return false;
        int cram = sl.getGameRules().get(GameRules.MAX_ENTITY_CRAMMING);
        Scan sc = SCAN.get();
        sc.self = self; sc.box = self.getBoundingBox(); sc.x = self.getX(); sc.z = self.getZ();
        sc.limit = cram > 0 ? cram - 1 : Integer.MAX_VALUE; sc.count = 0; sc.ok = true;
        @SuppressWarnings("unchecked")
        EntitySectionStorage<Entity> storage = ((EntityManagerAccessor<Entity>) (Object) ((ServerLevelEntityAccessor) sl).techperf$entityManager()).techperf$sectionStorage();
        storage.forEachAccessibleNonEmptySection(sc.box, sc);
        sc.self = null;
        return sc.ok;
    }

    /**
     * Vanilla's filter calls isPushable() -> onClimbable() on a living neighbour, and onClimbable() writes its
     * lastClimbablePos when it stands in a climbable block or a trapdoor. That write is a side effect the skip would
     * drop, so such a neighbour makes the call non-skippable.
     */
    private static boolean mayClimb(Entity o) {
        if (!(o instanceof LivingEntity le) || le.isSpectator() || !le.isAlive()) return false;
        net.minecraft.world.level.block.state.BlockState st = le.getInBlockState();
        return st.is(net.minecraft.tags.BlockTags.CLIMBABLE) || st.getBlock() instanceof net.minecraft.world.level.block.TrapDoorBlock;
    }

    /** Walks the entities touching the box (any order is fine: nothing is changed) and stops at the first that disqualifies. */
    private static final class Scan implements AbortableIterationConsumer<EntitySection<Entity>> {
        LivingEntity self; AABB box; double x, z; int limit, count; boolean ok;
        @Override public Continuation accept(EntitySection<Entity> section) {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(SectionScan.THRESHOLD)) {
                // Crowded section: the touching entities come from the packed boxes, so a crowd that is not one stack
                // is rejected without walking the whole section.
                SectionIndex idx = is.techperf$sectionIndex();
                SectionIndex.Gather g = SectionScan.gatherScratch();
                idx.gather(box, g);
                for (int k = 0, n = g.n; k < n; k++) {
                    int l = g.loc[k];
                    Entity o = idx.cell(l >>> 16).ents[l & 0xFFFF];
                    if (o == self) continue;
                    if (++count > limit || !pushVanilla(o.getClass()) || Mth.absMax(x - o.getX(), z - o.getZ()) >= 0.01F || mayClimb(o)) {
                        ok = false; return Continuation.ABORT;
                    }
                }
                return Continuation.CONTINUE;
            }
            for (Object obj : is.techperf$storage()) {
                Entity o = (Entity) obj;
                if (o == self || !o.getBoundingBox().intersects(box)) continue;
                if (++count > limit || !pushVanilla(o.getClass()) || Mth.absMax(x - o.getX(), z - o.getZ()) >= 0.01F || mayClimb(o)) {
                    ok = false; return Continuation.ABORT;
                }
            }
            return Continuation.CONTINUE;
        }
    }
    private static final ThreadLocal<Scan> SCAN = ThreadLocal.withInitial(Scan::new);

    /** Verify mode: run vanilla and check that nothing moved. */
    public static void verify(LivingEntity self, Runnable vanilla) {
        AABB box = self.getBoundingBox();
        List<Entity> raw = SectionScan.getEntities((ServerLevel) self.level(), self, box, e -> true, "push.stackedRaw");
        Vec3[] before = new Vec3[raw.size()];
        for (int i = 0; i < before.length; i++) before[i] = raw.get(i).getDeltaMovement();
        Vec3 me = self.getDeltaMovement();
        float hp = self.getHealth();
        vanilla.run();
        boolean same = me.equals(self.getDeltaMovement()) && hp == self.getHealth();
        for (int i = 0; i < before.length && same; i++) same = before[i].equals(raw.get(i).getDeltaMovement());
        Verify.check("push.stackedSkip", same, self);
    }
}
