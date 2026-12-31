// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tags;

import dev.techperf.tags.StateTagBits;
import net.minecraft.core.Holder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Any tag rebinding drops every remembered StateTagBits answer. */
@Mixin(Holder.Reference.class)
public abstract class TagBindEpochMixin {
    @Inject(method = "bindTags", at = @At("HEAD"))
    private void techperf$bump(java.util.Collection<?> tags, CallbackInfo ci) { StateTagBits.epoch++; }

    @Inject(method = "bindTags", at = @At("RETURN"))
    private void techperf$bumpAfter(java.util.Collection<?> tags, CallbackInfo ci) { StateTagBits.epoch++; }
}
