// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.shulker;

import dev.techperf.shulker.BlockFreeCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Shulkers that can't attach re-run the same block checks every tick. Answer the block part from BlockFreeCache. */
@Mixin(Shulker.class)
public abstract class ShulkerMixin {
    @Redirect(method = {"canStayAt", "teleportSomewhere"}, require = 2,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean techperf$noCollision(Level level, Entity entity, AABB box) {
        if (!(level instanceof ServerLevel sl)) return level.noCollision(entity, box);
        // Same as vanilla noCollision: blocks, then entities, then world border; all are side-effect free.
        if (!BlockFreeCache.noBlockCollision(sl, entity, box)) return false;
        return dev.techperf.shulker.ShulkerSpace.noEntityOrBorder(sl, entity, box);
    }
}
