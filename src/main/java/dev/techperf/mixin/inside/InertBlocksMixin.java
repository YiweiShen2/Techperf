// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.inside;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.collide.FreeSpace;
import dev.techperf.collide.InsideWalk;
import dev.techperf.util.Verify;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * After moving, every entity walks the blocks its box passed through and runs their "entity inside" effects. When every
 * block in the box around the whole path has none (air, stone, glass...), the walk changes nothing and is skipped, with
 * the empty effect list after it. Off: -Dtechperf.noInertSkip=true.
 */
@Mixin(Entity.class)
public abstract class InertBlocksMixin {
    @Shadow protected abstract AABB makeBoundingBox(Vec3 position);
    @Unique private boolean techperf$inert;

    @WrapOperation(method = "applyEffectsFromBlocks(Ljava/util/List;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/Entity;checkInsideBlocks(Ljava/util/List;Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;)V"))
    private void techperf$skipInert(Entity self, List<?> movements, InsideBlockEffectApplier.StepBasedCollector collector, Operation<Void> original) {
        boolean inert = InsideWalk.ON && self.level() instanceof ServerLevel sl && InsideWalk.usable(sl, self) && techperf$pathInert(sl, movements);
        this.techperf$inert = inert && !Verify.ON;
        if (!inert) { original.call(self, movements, collector); return; }
        if (Verify.ON) {
            original.call(self, movements, collector);
            Verify.check("inside.inert", ((InsideWalk.Collector) collector).techperf$isEmpty(), self);
        }
    }

    @WrapOperation(method = "applyEffectsFromBlocks(Ljava/util/List;Z)V", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/InsideBlockEffectApplier$StepBasedCollector;applyAndClear(Lnet/minecraft/world/entity/Entity;)V"))
    private void techperf$skipApply(InsideBlockEffectApplier.StepBasedCollector collector, Entity self, Operation<Void> original) {
        if (!this.techperf$inert) original.call(collector, self);
    }

    @Unique private boolean techperf$pathInert(ServerLevel level, List<?> movements) {
        double x0 = Double.POSITIVE_INFINITY, y0 = x0, z0 = x0, x1 = -x0, y1 = x1, z1 = x1;
        for (int i = 0, n = movements.size(); i < n; i++) {
            EntityMovementAccessor m = (EntityMovementAccessor) movements.get(i);
            for (int k = 0; k < 2; k++) {
                AABB b = this.makeBoundingBox(k == 0 ? m.techperf$from() : m.techperf$to());
                x0 = Math.min(x0, b.minX); y0 = Math.min(y0, b.minY); z0 = Math.min(z0, b.minZ);
                x1 = Math.max(x1, b.maxX); y1 = Math.max(y1, b.maxY); z1 = Math.max(z1, b.maxZ);
            }
        }
        return x0 <= x1 && FreeSpace.allInert(level, x0, y0, z0, x1, y1, z1);
    }
}
