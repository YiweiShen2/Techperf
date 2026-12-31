// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * LivingEntity.tickEffects on the server only walks activeEffects with an iterator. With no effects the walk does
 * nothing, but creating a HashMap iterator still scans the empty bucket table. Skip it then.
 * Off: -Dtechperf.noEmptyEffectsSkip=true.
 */
@Mixin(LivingEntity.class)
public abstract class EmptyEffectsMixin {
    private static final boolean ON = !Boolean.getBoolean("techperf.noEmptyEffectsSkip");
    @Shadow @Final private Map<Holder<MobEffect>, MobEffectInstance> activeEffects;

    @Inject(method = "tickEffects", at = @At("HEAD"), cancellable = true)
    private void techperf$noEffects(CallbackInfo ci) {
        if (ON && this.activeEffects.isEmpty() && ((LivingEntity) (Object) this).level() instanceof ServerLevel) ci.cancel();
    }
}
