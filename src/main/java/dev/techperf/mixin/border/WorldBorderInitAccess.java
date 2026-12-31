package dev.techperf.mixin.border;

import net.minecraft.world.level.border.WorldBorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WorldBorder.class)
public interface WorldBorderInitAccess {
    @Accessor("initialized") boolean techperf$initialized();
}
