// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pickup;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.util.Verify;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.monster.zombie.Zombie;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Zombie.canHoldItem is "itemStack.is(EGGS) && isBaby() && isPassenger() ? false : super". Zombies and zombified
 * piglins that can pick up loot ask it for every item near them every tick, and the egg tag lookup is the slow part.
 * The tag is only looked up when the zombie is a baby riding something; otherwise the condition is false whatever the
 * tag says, so the answer is the same. Off: -Dtechperf.noZombieHoldSkip=true
 */
@Mixin(Zombie.class)
public abstract class ZombieHoldItemMixin {
    @Unique private static final boolean ENABLED = !Boolean.getBoolean("techperf.noZombieHoldSkip");

    @WrapOperation(method = "canHoldItem", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/ItemStack;is(Lnet/minecraft/tags/TagKey;)Z"))
    private boolean techperf$tagLast(ItemStack stack, TagKey<Item> tag, Operation<Boolean> original) {
        if (!ENABLED) return original.call(stack, tag);
        Zombie self = (Zombie) (Object) this;
        if (self.isPassenger() && self.isBaby()) return original.call(stack, tag);
        if (Verify.ON) {
            // The tag result does not matter here; still check the whole condition is false either way.
            Verify.check("zombie.holdSkip", !(original.call(stack, tag) && self.isBaby() && self.isPassenger()), String.valueOf(self));
        }
        return false;
    }
}
