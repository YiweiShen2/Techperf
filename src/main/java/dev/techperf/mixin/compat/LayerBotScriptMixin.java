// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import dev.techperf.dim.DimThreads;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * LayerBot's (since 0.7.0 BuilderBot's) Script.step hands the tick to the bot's thread (the first put) and waits until the bot is done for this
 * tick. In between, the bot's thread belongs to the lane. See ModGuards.
 */
@Pseudo
@Mixin(targets = {"dev.layerbot.core.Script", "dev.builderbot.core.Script"}, remap = false)
public abstract class LayerBotScriptMixin {
    @Shadow(remap = false) @Final private Thread thread;

    @Inject(method = {"step(J)Ldev/layerbot/core/Script$Turn;", "step(J)Ldev/builderbot/core/Script$Turn;"}, remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/concurrent/SynchronousQueue;put(Ljava/lang/Object;)V", ordinal = 0, remap = false))
    private void techperf$lend(CallbackInfoReturnable<?> cir) { DimThreads.lend(this.thread); }

    @Inject(method = {"step(J)Ldev/layerbot/core/Script$Turn;", "step(J)Ldev/builderbot/core/Script$Turn;"}, remap = false, require = 0, at = @At("RETURN"))
    private void techperf$takeBack(CallbackInfoReturnable<?> cir) { DimThreads.takeBack(this.thread); }
}
