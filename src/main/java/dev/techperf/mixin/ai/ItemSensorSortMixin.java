// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ai;

import dev.techperf.ai.DistanceSort;
import java.util.Comparator;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.sensing.NearestItemSensor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Piglins, allays, foxes...: the nearby item list sorted by distance, see DistanceSort. */
@Mixin(NearestItemSensor.class)
public abstract class ItemSensorSortMixin {
    @Redirect(method = "doTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Mob;)V", require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/List;sort(Ljava/util/Comparator;)V"))
    private void techperf$sort(List<?> list, Comparator<?> c, ServerLevel level, Mob self) {
        DistanceSort.sort(list, c, self);
    }
}
