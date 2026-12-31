// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.border;

import dev.techperf.util.Verify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.border.WorldBorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * ServerLevel.getWorldBorder() looks the border up in the level's saved-data map and calls applyInitialSettings every
 * time. Once the border is in the map and initialized, the lookup always returns the same object (nothing replaces it:
 * the only other writer, world creation, writes only when the map has none) and applyInitialSettings does nothing.
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelBorderCacheMixin {
    @Unique private static final boolean ENABLED = !Boolean.getBoolean("techperf.noBorderCache");
    @Unique private WorldBorder techperf$border;

    @Inject(method = "getWorldBorder", at = @At("HEAD"), cancellable = true)
    private void techperf$cached(CallbackInfoReturnable<WorldBorder> cir) {
        WorldBorder b = techperf$border;
        if (b != null && !Verify.ON) cir.setReturnValue(b);
    }

    @Inject(method = "getWorldBorder", at = @At("RETURN"))
    private void techperf$store(CallbackInfoReturnable<WorldBorder> cir) {
        WorldBorder r = cir.getReturnValue();
        if (Verify.ON && techperf$border != null) Verify.check("border.cache", techperf$border == r, r);
        if (ENABLED && techperf$border == null && ((WorldBorderInitAccess) r).techperf$initialized()) techperf$border = r;
    }
}
