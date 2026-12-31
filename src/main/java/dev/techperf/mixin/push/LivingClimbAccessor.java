package dev.techperf.mixin.push;

import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingClimbAccessor {
    @Accessor("lastClimbablePos")
    void techperf$setLastClimbablePos(Optional<BlockPos> pos);

    @Accessor("lastClimbablePos")
    Optional<BlockPos> techperf$getLastClimbablePos();
}
