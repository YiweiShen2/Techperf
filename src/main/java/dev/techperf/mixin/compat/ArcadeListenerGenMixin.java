// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.compat.ArcadeGen;
import net.casual.arcade.events.SimpleListenerRegistry;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Any listener added to or cleared from an Arcade listener registry: the "nothing listens" cache starts over. */
@Pseudo
@Mixin(value = SimpleListenerRegistry.class, remap = false)
public abstract class ArcadeListenerGenMixin {
    @Inject(method = {"register(Ljava/lang/Class;Lnet/casual/arcade/events/EventListener;)V", "clear"}, at = {@At("HEAD"), @At("RETURN")}, remap = false, require = 0)
    private void techperf$bump(CallbackInfo ci) { ArcadeGen.bump(); }
}
