package dev.techperf.mixin.dimt;

import net.minecraft.server.level.ServerPlayerGameMode;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(ServerPlayerGameMode.class)
public interface DimGameModeAccessor {
    @Accessor("hasDelayedDestroy") boolean techperf$hasDelayedDestroy();
}
