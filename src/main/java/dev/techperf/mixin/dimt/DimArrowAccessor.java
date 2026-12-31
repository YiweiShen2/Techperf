package dev.techperf.mixin.dimt;

import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(AbstractArrow.class)
public interface DimArrowAccessor {
    @Invoker("isInGround") boolean techperf$isInGround();
}
