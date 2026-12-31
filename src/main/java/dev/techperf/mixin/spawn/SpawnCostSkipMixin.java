// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.spawn.SpawnCosts;
import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttribute;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link SpawnCosts}: the settings read here are only asked for this mob's spawn cost. */
@Mixin(NaturalSpawner.class)
public abstract class SpawnCostSkipMixin {
    @WrapOperation(method = "lambda$createState$0", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/attribute/EnvironmentAttributeSystem;getValue(Lnet/minecraft/world/attribute/EnvironmentAttribute;Lnet/minecraft/core/BlockPos;)Ljava/lang/Object;"))
    private static Object techperf$costOnly(EnvironmentAttributeSystem system, EnvironmentAttribute<?> attribute, BlockPos pos, Operation<Object> original,
                                            @Local(argsOnly = true) ServerLevel level, @Local(argsOnly = true) Entity entity) {
        if (!SpawnCosts.ON || !SpawnCosts.never(level, entity.getType())) return original.call(system, attribute, pos);
        if (Verify.ON) {
            Object real = original.call(system, attribute, pos);
            Verify.check("spawn.noCost", ((MobSpawnSettings) real).getMobSpawnCost(entity.getType()) == null, entity);
            return real;
        }
        return MobSpawnSettings.EMPTY;
    }
}
