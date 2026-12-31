package dev.techperf.mixin.item;

import java.util.List;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Entity.class)
public interface LastMovementsAccessor {
    @Accessor("finalMovementsThisTick") List<?> techperf$lastMovements();
}
