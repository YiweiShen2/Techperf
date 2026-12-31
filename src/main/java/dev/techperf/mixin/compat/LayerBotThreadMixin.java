// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/** The lane a LayerBot script thread is working for during its turn. See ModGuards. */
@Pseudo
@Mixin(targets = {"dev.layerbot.core.Script$BotThread", "dev.builderbot.core.Script$BotThread"}, remap = false)
public abstract class LayerBotThreadMixin implements DimThreads.LaneHelper {
    @Unique private volatile Object techperf$lane;

    @Override public void techperf$setLane(Object lane) { this.techperf$lane = lane; }
    @Override public Object techperf$lane() { return this.techperf$lane; }
}
