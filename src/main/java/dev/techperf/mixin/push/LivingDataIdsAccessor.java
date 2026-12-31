package dev.techperf.mixin.push;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LivingEntity.class)
public interface LivingDataIdsAccessor {
    @Accessor("DATA_HEALTH_ID")
    static EntityDataAccessor<Float> techperf$healthId() { throw new AssertionError(); }
    @Accessor("SLEEPING_POS_ID") static EntityDataAccessor<java.util.Optional<net.minecraft.core.BlockPos>> techperf$sleepingPosId() { throw new AssertionError(); }
}
