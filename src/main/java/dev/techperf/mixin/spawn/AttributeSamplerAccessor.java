package dev.techperf.mixin.spawn;

import java.util.List;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.world.attribute.EnvironmentAttributeSystem$ValueSampler")
public interface AttributeSamplerAccessor {
    @Accessor("allLayers") List<?> techperf$allLayers();
    @Accessor("baseValue") Object techperf$baseValue();
}
