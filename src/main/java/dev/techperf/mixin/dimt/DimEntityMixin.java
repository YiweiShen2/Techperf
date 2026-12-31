// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Entity.class)
public abstract class DimEntityMixin {
    @Shadow public abstract Level level();

    @Inject(method = "teleport", at = @At("HEAD"))
    private void techperf$teleport(TeleportTransition t, CallbackInfoReturnable<Entity> cir) { DimThreads.teleport(this.level(), t.newLevel()); }

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "handlePortal", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/PortalProcessor;getPortalDestination(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/Entity;)Lnet/minecraft/world/level/portal/TeleportTransition;"), require = 0)
    private TeleportTransition techperf$deferPortal(net.minecraft.world.entity.PortalProcessor proc, net.minecraft.server.level.ServerLevel from, Entity e,
                                                    com.llamalad7.mixinextras.injector.wrapoperation.Operation<TeleportTransition> original) {
        if (!(e instanceof net.minecraft.world.entity.player.Player) && DimThreads.deferPortal(e, from, () -> {
            if (!e.isAlive() || e.level() != from) return;
            TeleportTransition t = proc.getPortalDestination(from, e);
            if (t == null) return;
            net.minecraft.server.level.ServerLevel to = t.newLevel();
            if (from.isAllowedToEnterPortal(to) && (to.dimension() == from.dimension() || e.canTeleport(from, to))) e.teleport(t);
        })) return null;
        return original.call(proc, from, e);
    }
}
