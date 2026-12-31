// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ai;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.ai.GuardianTargets;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link GuardianTargets}. */
@Mixin(NearestAttackableTargetGoal.class)
public abstract class GuardianTargetMixin {
    @Shadow @Final protected TargetingConditions targetConditions;
    @Shadow @Final protected Class<?> targetType;
    @Unique private byte techperf$guardian;   // 0 unknown, 1 no, 2 a guardian's own target goal

    @WrapOperation(method = "findTarget", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<?> techperf$onlyTargets(Level level, Class<?> type, AABB box, Predicate<?> all, Operation<List<?>> original) {
        if (!GuardianTargets.ON || !(level instanceof ServerLevel sl)) return original.call(level, type, box, all);
        if (techperf$guardian == 0) {
            Object sel = ((TargetSelectorAccessor) (Object) this.targetConditions).techperf$selector();
            techperf$guardian = (byte) (this.targetType == LivingEntity.class && sel != null
                    && sel.getClass().getName().equals("net.minecraft.world.entity.monster.Guardian$GuardianAttackSelector") ? 2 : 1);
        }
        List<LivingEntity> l = techperf$guardian == 2 ? GuardianTargets.list(sl, box) : null;
        if (l == null) return original.call(level, type, box, all);
        if (Verify.ON) {
            List<Object> ref = new ArrayList<>();
            for (Object o : original.call(level, type, box, all)) if (GuardianTargets.isTarget((LivingEntity) o)) ref.add(o);
            Verify.check("target.guardian", ref.equals(l), ref + " vs " + l);
        }
        return l;
    }
}
