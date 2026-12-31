package dev.techperf.mixin.inside;

import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "net.minecraft.world.entity.Entity$Movement")
public interface EntityMovementAccessor {
    @Accessor("from") Vec3 techperf$from();
    @Accessor("to") Vec3 techperf$to();
}
