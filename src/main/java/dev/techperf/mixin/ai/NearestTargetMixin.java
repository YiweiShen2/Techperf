// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ai;

import dev.techperf.ai.NearestTarget;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Hostile mobs, golems, wolves, foxes...: find the nearest valid target nearest-first, see NearestTarget. */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class NearestTargetMixin {
    @Redirect(method = "findTarget", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getNearestEntity(Ljava/util/List;Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;Lnet/minecraft/world/entity/LivingEntity;DDD)Lnet/minecraft/world/entity/LivingEntity;"))
    private LivingEntity techperf$nearest(ServerLevel level, List<? extends LivingEntity> list, TargetingConditions cond,
                                          LivingEntity self, double x, double y, double z) {
        return NearestTarget.ENABLED ? NearestTarget.find(level, list, cond, self, x, y, z) : level.getNearestEntity(list, cond, self, x, y, z);
    }
}
