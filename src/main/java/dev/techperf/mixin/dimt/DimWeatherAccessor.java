// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Level.class)
public interface DimWeatherAccessor {
    @Accessor("rainLevel") float techperf$rain();
    @Accessor("oRainLevel") float techperf$rainBefore();
    @Accessor("thunderLevel") float techperf$thunder();
    @Accessor("oThunderLevel") float techperf$thunderBefore();
}
