// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.sleep;

import net.minecraft.server.level.ServerEntity;
import net.minecraft.world.entity.InterpolationTracker;
import net.minecraft.world.entity.UpdateInterval;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerEntity.class)
public interface ServerEntitySleepAccessor {
    @Accessor("tickCount") int techperf$tickCount();
    @Accessor("tickCount") void techperf$setTickCount(int v);
    @Accessor("updateInterval") UpdateInterval techperf$interval();
    @Accessor("interpolationTracker") InterpolationTracker techperf$path();
}
