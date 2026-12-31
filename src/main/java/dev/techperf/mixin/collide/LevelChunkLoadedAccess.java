package dev.techperf.mixin.collide;

import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelChunk.class)
public interface LevelChunkLoadedAccess {
    @Accessor("loaded") boolean techperf$loaded();
}
