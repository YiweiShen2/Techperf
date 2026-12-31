// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.rest;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(Entity.class)
public interface EntityRestAccessor {
    @Accessor("nextStep") float techperf$nextStep();
    @Accessor("onGroundNoBlocks") boolean techperf$onGroundNoBlocks();
    @Accessor("stuckSpeedMultiplier") Vec3 techperf$stuckSpeed();
    @Invoker("getOnPosLegacy") BlockPos techperf$onPosLegacy();
    @Invoker("getBlockPosBelowThatAffectsMyMovement") BlockPos techperf$posBelow();
}
