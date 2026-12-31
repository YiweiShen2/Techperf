// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.redstone;

import dev.techperf.redstone.WireMemo;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells {@link WireMemo} when a cascade of block updates starts and whether one is running. */
@Mixin(CollectingNeighborUpdater.class)
public class CascadeMixin implements WireMemo.Cascade {
    @Shadow @Final private Level level;
    @Shadow private int count;

    @Inject(method = "runUpdates", at = @At("HEAD"))
    private void techperf$cascade(CallbackInfo ci) {
        if (WireMemo.ON && this.level instanceof WireMemo.Holder h) h.techperf$wireMemo().next(this);
    }

    @Override public boolean techperf$running() { return this.count > 0; }
}
