// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.cart;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.HopperBlockEntity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Hoppers and hopper minecarts looking for a chest minecart or chest boat: in a crowded section only the entities near the spot are tested. */
@Mixin(HopperBlockEntity.class)
public abstract class HopperCartLookupMixin {
    @Unique private static final boolean TECHPERF$ON = !Boolean.getBoolean("techperf.noHopperCartLookup");

    @WrapOperation(method = "getEntityContainer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private static List<Entity> techperf$near(Level level, Entity except, AABB box, Predicate<? super Entity> filter, Operation<List<Entity>> original) {
        if (!TECHPERF$ON || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return original.call(level, except, box, filter);
        List<Entity> out = SectionScan.getEntities(sl, except, box, filter, "hopper.cartSection");
        if (Verify.ON) Verify.check("hopper.cartList", out.equals(original.call(level, except, box, filter)), box);
        return out;
    }
}
