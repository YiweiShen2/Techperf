// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.push.SectionScan;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import java.util.Optional;

/**
 * Projectiles (shulker bullets, arrows, tridents...) looking for an entity to hit: in a crowded section, only the
 * entities near the projectile's path are tested, through the same index as cramming. The returned list is exactly
 * Level.getEntities(projectile, box, filter). Higher priority so this wraps Lithium's own shortcut at the same call.
 */
@Mixin(value = ProjectileUtil.class, priority = 1500)
public abstract class ProjectileHitMixin {
    @org.spongepowered.asm.mixin.Unique private static final boolean ON = !Boolean.getBoolean("techperf.noProjectileIndex");

    @WrapOperation(method = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> techperf$indexedHits(Level level, Entity except, AABB box, Predicate<? super Entity> filter, Operation<List<Entity>> original) {
        if (!ON || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return original.call(level, except, box, filter);
        return SectionScan.getEntities(sl, except, box, filter, "projectile.sectionHits");
    }

    @org.spongepowered.asm.mixin.Unique private static final boolean LAZY = !Boolean.getBoolean("techperf.noLazyProjectileFilter");

    @org.spongepowered.asm.mixin.Unique private static final boolean PATH_BOX = !Boolean.getBoolean("techperf.noProjectilePathBox");

    /**
     * Same loop as vanilla, but the hit filter (canHitEntity: owner lookup, canBeHitByProjectile) is only asked for
     * entities the path actually crosses closer than the best hit so far. Vanilla asks it for every entity in the box
     * first. The filter has no side effects, entities are visited in the same order, and an entity is taken under
     * the same "closer than best" rule, so the result is the same.
     */
    @Inject(method = "getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;",
            at = @At("HEAD"), cancellable = true)
    private static void techperf$lazyFilter(Level level, Entity projectile, Vec3 from, Vec3 to, AABB box, Predicate<Entity> filter, float margin, CallbackInfoReturnable<EntityHitResult> cir) {
        if (!ON || !LAZY || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return;
        // A hit needs the entity's box, widened by the margin, to touch the path itself (AABB.clip allows 1.0E-7 beyond
        // the box), so in a crowd of bullets and shulkers only the few entities on the path are collected.
        List<Entity> all = PATH_BOX ? SectionScan.getAlongPath(sl, projectile, box, new AABB(from, to).inflate(margin + 1.0E-4))
                : SectionScan.getEntities(sl, projectile, box, e -> true, "projectile.sectionHits");
        double best = Double.MAX_VALUE;
        Vec3 bestPos = null;
        Entity hit = null;
        for (int i = 0, n = all.size(); i < n; i++) {
            Entity e = all.get(i);
            Optional<Vec3> p = e.getBoundingBox().inflate(margin).clip(from, to);
            if (p.isPresent()) {
                double d = from.distanceToSqr(p.get());
                if (d < best && filter.test(e)) { hit = e; best = d; bestPos = p.get(); }
            }
        }
        EntityHitResult res = hit == null ? null : new EntityHitResult(hit, bestPos);
        if (dev.techperf.util.Verify.ON) {
            double rb = Double.MAX_VALUE; Entity rh = null; Vec3 rp = null;
            for (Entity e : level.getEntities(projectile, box, filter)) {
                Optional<Vec3> p = e.getBoundingBox().inflate(margin).clip(from, to);
                if (p.isPresent()) { double d = from.distanceToSqr(p.get()); if (d < rb) { rh = e; rb = d; rp = p.get(); } }
            }
            dev.techperf.util.Verify.check("projectile.lazyFilter", rh == hit && java.util.Objects.equals(rp, bestPos), projectile + " ref=" + rh + " fast=" + hit);
        }
        cir.setReturnValue(res);
    }
}
