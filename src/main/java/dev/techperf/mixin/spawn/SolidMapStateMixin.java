package dev.techperf.mixin.spawn;

import dev.techperf.spawn.SolidMap;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(BlockState.class)
public abstract class SolidMapStateMixin implements SolidMap.StateFlag {
    @Unique private byte techperf$solidFlag;
    @Override public byte techperf$solidFlag() { return techperf$solidFlag; }
    @Override public void techperf$setSolidFlag(byte f) { techperf$solidFlag = f; }
}
