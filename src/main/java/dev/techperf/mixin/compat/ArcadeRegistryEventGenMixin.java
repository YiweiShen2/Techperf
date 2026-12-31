// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.compat.ArcadeGen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Arcade's registry-loaded listeners changed: the "nothing listens" cache starts over. */
@Pseudo
@Mixin(targets = "net.casual.arcade.events.server.registry.RegistryEventHandler", remap = false)
public abstract class ArcadeRegistryEventGenMixin {
    @Inject(method = "register", at = {@At("HEAD"), @At("RETURN")}, remap = false, require = 0)
    private static void techperf$bump(CallbackInfo ci) { ArcadeGen.bump(); }
}
