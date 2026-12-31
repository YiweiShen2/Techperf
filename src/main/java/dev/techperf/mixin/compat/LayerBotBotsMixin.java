// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** LayerBot actions that concern every level (chat to all ops, the saved bot list): after the earlier levels are done. */
@Pseudo
@Mixin(targets = {"dev.layerbot.server.Bots", "dev.builderbot.server.Bots"}, remap = false)
public abstract class LayerBotBotsMixin {
    @Inject(method = {"tell", "finished", "remove"}, remap = false, require = 0, at = @At("HEAD"))
    private void techperf$allLevels(CallbackInfo ci) { DimThreads.shared("layerbot"); }
}
