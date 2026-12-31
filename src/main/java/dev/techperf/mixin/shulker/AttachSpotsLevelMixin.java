// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.shulker;

import dev.techperf.shulker.AttachSpots;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public abstract class AttachSpotsLevelMixin implements AttachSpots.Holder {
    @Unique private AttachSpots techperf$attachSpots;

    @Override
    public AttachSpots techperf$attachSpots() {
        if (techperf$attachSpots == null) techperf$attachSpots = new AttachSpots();   // most levels never need one
        return techperf$attachSpots;
    }

    @Override
    public AttachSpots techperf$attachSpotsIfUsed() { return techperf$attachSpots; }
}
