// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.typed;

import dev.techperf.typed.CountedSection;
import dev.techperf.typed.CountedStorage;
import dev.techperf.typed.EntityCounts;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(EntitySectionStorage.class)
public abstract class EntitySectionStorageCountsMixin implements CountedStorage {
    @Unique private final EntityCounts techperf$counts = new EntityCounts();

    @Override public EntityCounts techperf$counts() { return this.techperf$counts; }

    @Inject(method = "createSection", at = @At("RETURN"))
    private void techperf$giveCounts(long key, CallbackInfoReturnable<EntitySection<?>> cir) {
        ((CountedSection) cir.getReturnValue()).techperf$setCounts(this.techperf$counts);
    }
}
