// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import com.google.common.collect.ImmutableList;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.util.PlainRiders;
import dev.techperf.util.Verify;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Entity.isLocalInstanceAuthoritative ("does this side move the entity?") is asked several times per tick. On the
 * server, for anything but a player and with nobody riding, it is always true; Carpet's fake player check, which only
 * concerns players and what they ride, is then not needed either. Off: -Dtechperf.noAuthoritySkip=true.
 */
@Mixin(value = Entity.class, priority = 1500)
public abstract class LocalAuthorityMixin {
    @Shadow private Level level;
    @Shadow private ImmutableList<Entity> passengers;
    @Unique private byte techperf$plainRider;   // 0 unknown, 1 no, 2 yes

    @WrapMethod(method = "isLocalInstanceAuthoritative")
    private boolean techperf$noRider(Operation<Boolean> original) {
        if (this.techperf$plainRider == 0) this.techperf$plainRider = (byte) (PlainRiders.ON && PlainRiders.PLAIN.get(getClass()) ? 2 : 1);
        if (this.techperf$plainRider == 2 && this.passengers.isEmpty() && !this.level.isClientSide()) {
            if (Verify.ON) Verify.check("upkeep.authority", original.call(), this);
            return true;
        }
        return original.call();
    }
}
