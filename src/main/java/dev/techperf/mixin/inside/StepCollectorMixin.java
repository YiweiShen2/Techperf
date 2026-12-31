// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.inside;

import dev.techperf.collide.InsideWalk;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InsideBlockEffectApplier;
import net.minecraft.world.entity.InsideBlockEffectType;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** For the verify check in InertBlocksMixin. */
@Mixin(InsideBlockEffectApplier.StepBasedCollector.class)
public class StepCollectorMixin implements InsideWalk.Collector {
    @Shadow @Final private Set<InsideBlockEffectType> effectsInStep;
    @Shadow @Final private Map<InsideBlockEffectType, List<Consumer<Entity>>> beforeEffectsInStep;
    @Shadow @Final private Map<InsideBlockEffectType, List<Consumer<Entity>>> afterEffectsInStep;
    @Shadow @Final private List<Consumer<Entity>> finalEffects;

    /** Lithium leaves these fields null until something is added. */
    @Override public boolean techperf$isEmpty() {
        return (effectsInStep == null || effectsInStep.isEmpty()) && (finalEffects == null || finalEffects.isEmpty())
                && techperf$none(beforeEffectsInStep) && techperf$none(afterEffectsInStep);
    }

    @org.spongepowered.asm.mixin.Unique private static boolean techperf$none(Map<InsideBlockEffectType, List<Consumer<Entity>>> m) {
        if (m != null) for (var l : m.values()) if (!l.isEmpty()) return false;
        return true;
    }
}
