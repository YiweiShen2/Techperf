// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.collide;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.collide.CollideCache;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Entity.class)
public class EntityCollideCacheMixin implements CollideCache.Holder {
    @Unique private CollideCache techperf$cc;

    @Override public CollideCache techperf$collideCache() {
        CollideCache c = techperf$cc;
        if (c == null) techperf$cc = c = new CollideCache();
        return c;
    }

    @Unique private CollideCache techperf$sc;

    @com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "checkSupportingBlock",
            at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;findSupportingBlock(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/Optional;"))
    private java.util.Optional<net.minecraft.core.BlockPos> techperf$cachedSupport(net.minecraft.world.level.Level level, Entity e, net.minecraft.world.phys.AABB box, Operation<java.util.Optional<net.minecraft.core.BlockPos>> original) {
        if (!CollideCache.ENABLED || !CollideCache.SUPPORT || e != (Object) this) return original.call(level, e, box);
        if (e instanceof dev.techperf.collide.RestItem.Holder h && h.techperf$quiet())
            return h.techperf$restItem().support((net.minecraft.world.entity.item.ItemEntity) e, () -> original.call(level, e, box));
        CollideCache c = techperf$sc;
        if (c == null) techperf$sc = c = CollideCache.forSupport();
        return c.support(e, box, () -> original.call(level, e, box));
    }

    @WrapMethod(method = "collide")
    private Vec3 techperf$cachedCollide(Vec3 movement, Operation<Vec3> original) {
        if (!CollideCache.ENABLED) return original.call(movement);
        return techperf$collideCache().collide((Entity) (Object) this, movement, m -> {
            Entity self = (Entity) (Object) this;
            if (dev.techperf.collide.FreeSpace.ON && self.level() instanceof net.minecraft.server.level.ServerLevel sl) {
                Vec3 r = dev.techperf.collide.FreeSpace.collide(sl, self, m);
                if (r != null) {
                    if (dev.techperf.util.Verify.ON) {
                        Vec3 real = original.call(m);
                        dev.techperf.util.Verify.check("free.collide", real.equals(r), self + " " + self.getBoundingBox() + " " + m + " " + real + " vs " + r);
                        return real;
                    }
                    return r;
                }
            }
            return original.call(m);
        });
    }
}
