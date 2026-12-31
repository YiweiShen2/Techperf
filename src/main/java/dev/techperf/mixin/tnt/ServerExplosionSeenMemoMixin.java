// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tnt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.tnt.ExplosionRays;
import dev.techperf.tnt.OpenView;
import dev.techperf.tnt.SeenMemo;
import dev.techperf.util.Verify;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Exposure from a bit map of the blocks ({@link OpenView}); where that can't answer, stacked TNT share one answer ({@link SeenMemo}). */
@Mixin(ServerExplosion.class)
public abstract class ServerExplosionSeenMemoMixin {
    @Unique private SeenMemo techperf$memo;

    @WrapOperation(method = "hurtEntities", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/ServerExplosion;getSeenPercent(Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/entity/Entity;)F"))
    private float techperf$seen(Vec3 center, Entity entity, Operation<Float> original) {
        if (ExplosionRays.carpetChangesExplosions()) return original.call(center, entity);
        Operation<Float> work = original;
        if (OpenView.ENABLED && ExplosionRays.VIEW_SAFE) {
            if (OpenView.open(center, entity)) {
                if (Verify.ON) OpenView.check(1.0F, original.call(center, entity), entity);
                return 1.0F;
            }
            work = args -> {
                float f = OpenView.seen(center, entity);
                if (f != f) return original.call(center, entity);
                if (Verify.ON) OpenView.check(f, original.call(center, entity), entity);
                return f;
            };
        }
        if (!SeenMemo.ENABLED || !SeenMemo.eligible(entity)) return work.call(center, entity);
        SeenMemo m = techperf$memo;
        if (m == null) techperf$memo = m = new SeenMemo();
        return m.get(center, entity, work);
    }
}
