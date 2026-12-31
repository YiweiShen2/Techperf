package dev.techperf.mixin.spawn;

import java.util.Map;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EnvironmentAttributeSystem.class)
public interface AttributeSystemAccessor {
    @Accessor("attributeSamplers") Map<?, ?> techperf$samplers();
}
