// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.techperf.dim.DimThreads;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A mob's target can be a player who has since moved to another level. */
@Mixin(Mob.class)
public abstract class DimMobMixin {
    @ModifyReturnValue(method = "getTarget", at = @At("RETURN"))
    private LivingEntity techperf$target(LivingEntity t) {
        if (t != null && DimThreads.concurrentPhase && t.level() != ((Mob) (Object) this).level() && !DimThreads.fast) DimThreads.shared("crossLevelTarget");
        return t;
    }
}
