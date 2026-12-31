// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pushskip;

import dev.techperf.push.StackedPushSkip;
import dev.techperf.util.Verify;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(LivingEntity.class)
public abstract class StackedPushSkipMixin {
    @Shadow protected abstract void pushEntities();
    @Unique private boolean techperf$inVerify;
    /** After a failed check, wait before checking again (1, 3, 7, ... up to 63 ticks) so crowds that never qualify pay little. */
    @Unique private int techperf$pushCooldown, techperf$pushBackoff;

    @Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
    private void techperf$skipStacked(CallbackInfo ci) {
        if (techperf$inVerify) return;
        if (dev.techperf.push.FastPush.ENABLED) {
            if (dev.techperf.push.FastPush.tryPush((LivingEntity) (Object) this)) ci.cancel();
            return;
        }
        if (!StackedPushSkip.ENABLED) return;
        if (techperf$pushCooldown > 0) { techperf$pushCooldown--; return; }
        LivingEntity self = (LivingEntity) (Object) this;
        if (!StackedPushSkip.noOp(self)) {
            techperf$pushBackoff = Math.min(techperf$pushBackoff * 2 + 1, 63);
            techperf$pushCooldown = techperf$pushBackoff;
            return;
        }
        techperf$pushBackoff = 0;
        StackedPushSkip.skips++;
        if (Verify.ON) {
            techperf$inVerify = true;
            try { StackedPushSkip.verify(self, this::pushEntities); } finally { techperf$inVerify = false; }
        }
        ci.cancel();
    }
}
