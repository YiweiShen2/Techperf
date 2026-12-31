// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dim;

import dev.techperf.dim.DimStats;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class EntityDimStatsMixin {
    @Inject(method = "<init>", at = @At("RETURN"))
    private void techperf$created(EntityType<?> t, Level l, CallbackInfo ci) { if (DimStats.ON) DimStats.shared("entityId"); }

    @Inject(method = "teleport(Lnet/minecraft/world/level/portal/TeleportTransition;)Lnet/minecraft/world/entity/Entity;", at = @At("HEAD"))
    private void techperf$tp(TeleportTransition tt, CallbackInfoReturnable<Entity> cir) {
        if (DimStats.ON && ((Entity) (Object) this).level() instanceof ServerLevel from) {
            if (tt.newLevel() != from) DimStats.shared("teleport");
            DimStats.teleport(from, tt.newLevel());
        }
    }
}
