package dev.techperf.mixin.dimt;

import net.minecraft.world.level.block.RedstoneWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(RedstoneWireBlock.class)
public interface DimRedstoneWireAccessor {
    @Accessor("shouldSignal") boolean techperf$shouldSignal();
    @Accessor("shouldSignal") void techperf$setShouldSignal(boolean v);
}
