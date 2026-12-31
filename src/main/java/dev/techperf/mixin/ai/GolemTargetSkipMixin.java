// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ai;

import dev.techperf.mixin.push.EntityManagerAccessor;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import dev.techperf.typed.EnemyCounted;
import dev.techperf.util.Verify;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.animal.golem.IronGolem;
import net.minecraft.world.entity.animal.golem.SnowGolem;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Iron and snow golems look for a Mob target that is a hostile mob (Enemy; iron golems also leave creepers alone).
 * Guardians look for a LivingEntity target that is a player, squid or axolotl. Vanilla lists every mob or living entity
 * in the search box (the villagers, or all the other guardians) and then tests each one. When no entity section the box
 * touches holds a single possible target, nothing there can pass the test, so the target is null without the search.
 * Off: -Dtechperf.noGolemTargetSkip=true
 */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class GolemTargetSkipMixin<T extends LivingEntity> extends TargetGoal {
    @Unique private static final boolean ENABLED = !Boolean.getBoolean("techperf.noGolemTargetSkip");
    @Unique private static final ThreadLocal<Boolean> techperf$inner = new ThreadLocal<>();

    @Shadow @Final protected Class<T> targetType;
    @Shadow @Nullable protected LivingEntity target;
    @Shadow protected abstract AABB getTargetSearchArea(double d);
    @Shadow protected abstract void findTarget();

    private GolemTargetSkipMixin() { super(null, false); }

    @Inject(method = "findTarget", at = @At("HEAD"), cancellable = true)
    private void techperf$noEnemyNear(CallbackInfo ci) {
        if (!ENABLED || techperf$inner.get() != null) return;
        Mob m = this.mob;
        Class<?> mc = m.getClass();
        boolean guardian;
        if (targetType == Mob.class && (mc == IronGolem.class || mc == SnowGolem.class)) guardian = false;
        else if (targetType == LivingEntity.class && (mc == Guardian.class || mc == ElderGuardian.class)) guardian = true;
        else return;
        if (!(m.level() instanceof ServerLevel level) || !dev.techperf.push.SectionScan.usable(level)) return;
        AABB box = getTargetSearchArea(getFollowDistance());
        @SuppressWarnings("unchecked")
        EntitySectionStorage<Entity> st = ((EntityManagerAccessor<Entity>) (Object) ((ServerLevelEntityAccessor) level).techperf$entityManager()).techperf$sectionStorage();
        int x0 = SectionPos.posToSectionCoord(box.minX - 2.0), x1 = SectionPos.posToSectionCoord(box.maxX + 2.0);
        int y0 = SectionPos.posToSectionCoord(box.minY - 4.0), y1 = SectionPos.posToSectionCoord(box.maxY + 2.0);
        int z0 = SectionPos.posToSectionCoord(box.minZ - 2.0), z1 = SectionPos.posToSectionCoord(box.maxZ + 2.0);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 512) return;
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
            EntitySection<Entity> s = st.getSection(SectionPos.asLong(x, y, z));
            if (s != null && (guardian ? ((EnemyCounted) s).techperf$guardianPrey() : ((EnemyCounted) s).techperf$enemies()) > 0) return;
        }
        if (Verify.ON) {
            techperf$inner.set(Boolean.TRUE);
            try { findTarget(); } finally { techperf$inner.remove(); }
            Verify.check("golem.targetSkip", this.target == null, m + " found " + this.target);
        }
        dev.techperf.ai.GolemSkip.skips++;
        this.target = null;
        ci.cancel();
    }
}
