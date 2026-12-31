// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dim;

import dev.techperf.dim.DimStats;
import java.util.function.BooleanSupplier;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ServerLevel.class)
public class DimStatsMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void techperf$begin(BooleanSupplier b, CallbackInfo ci) { if (DimStats.ON) DimStats.begin((ServerLevel) (Object) this); }
    @Inject(method = "tick", at = @At("RETURN"))
    private void techperf$end(BooleanSupplier b, CallbackInfo ci) { if (DimStats.ON) DimStats.end((ServerLevel) (Object) this); }
}
