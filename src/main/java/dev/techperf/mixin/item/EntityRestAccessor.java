// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.item;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Private fields of Entity that the shortened tick of a lying item reads or counts (see RestingItemMixin). */
@Mixin(Entity.class)
public interface EntityRestAccessor {
    @Accessor("portalCooldown") int techperf$portalCooldown();
    @Accessor("invulnerableTime") int techperf$invulnerableTime();
    @Accessor("hasVisualFire") boolean techperf$visualFire();
    @Accessor("extinguishSoundCooldown") int techperf$extinguishCooldown();
    @Accessor("extinguishSoundCooldown") void techperf$setExtinguishCooldown(int v);
    @Accessor("lastKnownSpeed") Vec3 techperf$knownSpeed();
    @Accessor("lastKnownPosition") Vec3 techperf$knownPosition();
}
