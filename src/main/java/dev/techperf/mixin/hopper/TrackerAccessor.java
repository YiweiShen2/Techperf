// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.hopper;

import java.util.ArrayList;
import net.caffeinemc.mods.lithium.common.tracking.entity.SectionedEntityMovementTracker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(value = SectionedEntityMovementTracker.class, remap = false)
public interface TrackerAccessor {
    @Accessor("clazz") Object techperf$clazz();
    @Accessor("sortedSections") ArrayList<EntitySection<Entity>> techperf$sections();
    @Accessor("sectionVisible") boolean[] techperf$visible();
}
