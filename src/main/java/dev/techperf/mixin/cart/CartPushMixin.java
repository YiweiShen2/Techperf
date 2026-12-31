// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.cart;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.push.CartStack;
import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;
import net.minecraft.world.entity.vehicle.minecart.OldMinecartBehavior;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** A minecart looking for others to push skips the ones at its own spot, see {@link CartStack}. Higher priority so this wraps Lithium's own lookup. */
@Mixin(value = OldMinecartBehavior.class, priority = 1500)
public abstract class CartPushMixin {
    @WrapOperation(method = "pushAndPickupEntities", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<Entity> techperf$others(Level level, Entity cart, AABB box, Operation<List<Entity>> original) {
        if (!CartStack.ON || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return original.call(level, cart, box);
        List<Entity> out = SectionScan.getForCart(sl, cart, box);
        // The caller only pushes minecarts and ignores everything else.
        out.removeIf(e -> !(e instanceof AbstractMinecart));
        if (Verify.ON) {
            List<Entity> ref = new ArrayList<>(original.call(level, cart, box));
            ref.removeIf(e -> !(e instanceof AbstractMinecart) || CartStack.noPush(e, cart.getX(), cart.getZ()));
            boolean same = ref.size() == out.size();
            for (int i = 0; same && i < ref.size(); i++) same = ref.get(i) == out.get(i);
            Verify.check("cart.pushList", same, cart + " " + ref.size() + " vs " + out.size());
        }
        return out;
    }
}
