// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.collide;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.collide.CollideCache;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link CollideCache#noCollision}: ItemEntity.tick's stuck-in-a-block check, remembered for resting items. */
@Mixin(ItemEntity.class)
public abstract class ItemNoCollisionCacheMixin {
    @Unique private CollideCache techperf$nc;

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean techperf$cachedNoCollision(Level level, Entity e, AABB box, Operation<Boolean> original) {
        if (!CollideCache.ENABLED || !CollideCache.ITEMS || level.isClientSide()) return original.call(level, e, box);
        CollideCache c = techperf$nc;
        if (c == null) techperf$nc = c = new CollideCache();
        return c.noCollision(e, box, () -> {
            if (dev.techperf.collide.FreeSpace.ON && level instanceof net.minecraft.server.level.ServerLevel sl && dev.techperf.collide.FreeSpace.certainlyFree(sl, e, box)) {
                if (dev.techperf.util.Verify.ON) dev.techperf.util.Verify.check("free.noCollision", original.call(level, e, box), e + " " + box);
                return true;
            }
            return original.call(level, e, box);
        });
    }
}
