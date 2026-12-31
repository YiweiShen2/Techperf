package dev.techperf.mixin.dimt;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Projectile.class)
public interface DimProjectileOwnerAccessor {
    @Accessor("owner") EntityReference<Entity> techperf$owner();
}
