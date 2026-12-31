package dev.techperf.mixin.ai;

import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(TargetingConditions.class)
public interface TargetSelectorAccessor {
    @Accessor("selector") TargetingConditions.Selector techperf$selector();
}
