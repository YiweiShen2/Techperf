package dev.techperf.mixin.pathing;

import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(PathNavigationRegion.class)
public interface PathNavigationRegionAccessor {
    @Accessor("centerX") int techperf$centerX();
    @Accessor("centerZ") int techperf$centerZ();
    @Accessor("chunks") ChunkAccess[][] techperf$chunks();
}
