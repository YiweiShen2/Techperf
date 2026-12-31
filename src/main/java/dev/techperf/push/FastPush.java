// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import dev.techperf.util.Verify;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

/**
 * LivingEntity.pushEntities in one pass, after Accelerated Recoiling's idea: collect the pushable entities (vanilla
 * order, same filter, see {@link SectionScan#collectPushable}) into a scratch buffer instead of a new list, run
 * vanilla's cramming step on it unchanged, then call {@code other.push(this)} on each entity in order, except where
 * that call is known to do nothing.
 * <p>
 * Vanilla LivingEntity.doPush(other) is {@code other.push(this)}. Entity.push(Entity) (and LivingEntity's, which only
 * adds a side-effect-free isSleeping check, and AbstractCubeMob's (slimes, magma cubes), which only adds damage when the pusher is an iron golem)
 * returns without touching anything when Mth.absMax(this.x - other.x, this.z - other.z) &lt; 0.01F. In a crammed
 * farm most neighbours stand on exactly the same spot, so those calls are skipped; the x, z used come from the
 * section index copies (kept equal to getX/getZ by setPosRaw, checked in verify mode).
 * <p>
 * Used only when: server level ticked by this thread, no dragon parts, the pusher's class keeps the vanilla doPush,
 * and the pusher is not a passenger or vehicle. Everything else goes to vanilla. Off: -Dtechperf.noFastPush=true.
 */
public final class FastPush {
    private FastPush() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noFastPush");
    /** The section index for Level.getPushableEntities. Off: -Dtechperf.noPushIndex=true. */
    public static final boolean INDEX = !Boolean.getBoolean("techperf.noPushIndex");
    public static long calls, pushes, skipped;
    /** Run Entity.push(Entity) inline for plain mobs (no per-pair virtual calls, pusher's isPushable asked once). */
    static final boolean INLINE = !Boolean.getBoolean("techperf.noFastPushInline");

    private static final String PUSH, DO_PUSH;
    static {

        PUSH = "push";
        DO_PUSH = "doPush";
    }

    /** The class that declares the push/doPush(Entity) this class runs. */
    private static Class<?> declarer(Class<?> c, String name) {
        for (Class<?> k = c; k != null; k = k.getSuperclass())
            for (Method mt : k.getDeclaredMethods())
                if (mt.getName().equals(name) && mt.getParameterCount() == 1 && mt.getParameterTypes()[0] == Entity.class) return k;
        return null;
    }
    /** push(Entity) is a no-op below the 0.01 threshold when the pusher is not an iron golem. */
    private static final ClassValue<Boolean> SKIPPABLE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            Class<?> d = declarer(c, PUSH);
            return d == Entity.class || d == LivingEntity.class || d == AbstractCubeMob.class;
        }
    };
    private static final ClassValue<Boolean> DOPUSH_VANILLA = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) { return declarer(c, DO_PUSH) == LivingEntity.class; }
    };

    private static final ThreadLocal<SectionScan.Buf> BUF = ThreadLocal.withInitial(SectionScan.Buf::new);

    /** Runs pushEntities for {@code self} and returns true, or returns false (nothing done) to let vanilla run. */
    public static boolean tryPush(LivingEntity self) {
        if (!(self.level() instanceof ServerLevel sl) || !SectionScan.usable(sl)) return false;
        if (!DOPUSH_VANILLA.get(self.getClass())) return false;   // also rules out iron golems (AbstractCubeMob.push check)
        if (!sl.dragonParts().isEmpty() || self.isPassenger() || self.isVehicle()) return false;
        SectionScan.Buf b = BUF.get();
        if (b.n != 0) return false;   // re-entered: leave it to vanilla
        AABB box = self.getBoundingBox();
        SectionScan.collectPushable(sl, self, box, b);
        try {
            calls++;
            int n = b.n;
            if (Verify.ON) verify(sl, self, box, b);
            if (n == 0) return true;
            int cram = sl.getGameRules().get(GameRules.MAX_ENTITY_CRAMMING);
            if (cram > 0 && n > cram - 1 && self.getRandom().nextInt(4) == 0) {
                int j = 0;
                for (int i = 0; i < n; i++) if (!b.ents[i].isPassenger()) j++;
                if (j > cram - 1) self.hurtServer(sl, self.damageSources().cramming(), 6.0F);
            }
            double sx = self.getX(), sz = self.getZ();
            Entity[] ents = b.ents; double[] xz = b.xz;
            int selfPushable = -1;   // self.isPushable(), asked once when first needed (it cannot change in this loop)
            for (int i = 0; i < n; i++) {
                Entity o = ents[i];
                double d = sx - xz[i << 1], e = sz - xz[(i << 1) + 1];
                double f = Mth.absMax(d, e);
                // Entity.push: d = pusher.getX() - this.getX(), e likewise, nothing happens if absMax(d, e) < 0.01F
                if (f < 0.01F && SKIPPABLE.get(o.getClass())) { skipped++; continue; }
                pushes++;
                if (!INLINE || !(o instanceof LivingEntity t) || !SKIPPABLE.get(o.getClass())) { o.push(self); continue; }
                // Inlined LivingEntity.push(self) / AbstractCubeMob.push(self) for a mob from the pushable list. Not the same
                // vehicle: self has no vehicle and no passengers. this.isPushable() is true (it just passed the
                // pushable filter and nothing since can change it); AbstractCubeMob's iron golem damage needs an iron golem
                // pusher, and self is not one.
                if (Verify.ON && b.awake[i]) Verify.check("push.awake", !t.isSleeping(), t);
                if (!b.awake[i] && t.isSleeping()) continue;
                if (self.noPhysics || t.noPhysics) continue;
                if (f >= 0.01F) {
                    f = Math.sqrt(f);
                    d /= f;
                    e /= f;
                    double g = 1.0 / f;
                    if (g > 1.0) g = 1.0;
                    d *= g;
                    e *= g;
                    d *= 0.05F;
                    e *= 0.05F;
                    if (Verify.ON) Verify.check("push.inlineTarget", t.isPushable(), t);
                    if (!t.isVehicle()) t.push(-d, 0.0, -e);
                    if (selfPushable < 0) selfPushable = self.isPushable() ? 1 : 0;
                    if (selfPushable == 1) self.push(d, 0.0, e);
                }
            }
            return true;
        } finally {
            b.clear();
        }
    }

    private static void verify(ServerLevel sl, LivingEntity self, AABB box, SectionScan.Buf b) {
        List<Entity>[] holder = new List[1];
        SectionScan.undoClimbProbe(sl, self, box, () -> holder[0] = SectionScan.getEntities(sl, self, box, EntitySelector.pushableBy(self), "push.fastRef"));
        List<Entity> ref = holder[0];
        boolean same = ref.size() == b.n;
        for (int i = 0; same && i < b.n; i++) same = ref.get(i) == b.ents[i];
        Verify.check("push.fastList", same, self);
        for (int i = 0; i < b.n; i++) {
            Entity o = b.ents[i];
            boolean skip = Mth.absMax(self.getX() - b.xz[i << 1], self.getZ() - b.xz[(i << 1) + 1]) < 0.01F && SKIPPABLE.get(o.getClass());
            if (skip) Verify.check("push.fastSkip", Mth.absMax(self.getX() - o.getX(), self.getZ() - o.getZ()) < 0.01F && !(self instanceof net.minecraft.world.entity.animal.golem.IronGolem), o);
        }
    }
}
