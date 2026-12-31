// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.compat.ArcadeGen;
import net.casual.arcade.events.GlobalEventHandler;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A listener provider added to or removed from Arcade's global handler: the "nothing listens" cache starts over. */
@Pseudo
@Mixin(value = GlobalEventHandler.class, remap = false)
public abstract class ArcadeProviderGenMixin {
    @Inject(method = {"addProvider", "removeProvider", "addInjectedProvider", "removeInjectedProvider",
            "register(Ljava/lang/Class;Lnet/casual/arcade/events/EventListener;)V"}, at = {@At("HEAD"), @At("RETURN")}, remap = false, require = 0)
    private void techperf$bump(CallbackInfo ci) { ArcadeGen.bump(); }
}
