// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.sleep;

import dev.techperf.collide.ItemSleep;
import net.minecraft.server.level.ServerEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.InterpolationTracker;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Between two updates of a sleeping item the tracker only counts ticks. They are counted here and handed over together
 * when the next update is due or the item has anything to send.
 */
@Mixin(targets = "net.minecraft.server.level.ChunkMap$TrackedEntity")
public abstract class TrackedEntitySleepMixin {
    @Shadow @Final private ServerEntity serverEntity;
    @Shadow @Final private Entity entity;
    @Shadow private boolean sectionPosChanged;
    @Unique private int techperf$left, techperf$skipped;

    @Inject(method = "sendChanges", at = @At("HEAD"), cancellable = true)
    private void techperf$nothingToSend(CallbackInfo ci) {
        if (!(this.entity instanceof ItemSleep.Sleeper item)) return;
        boolean idle = !this.sectionPosChanged && !this.entity.needsSync && !this.entity.syncPosition && !this.entity.syncVelocity
                && this.entity.level() instanceof ServerLevel sl && ItemSleep.of(sl).asleep(item);
        ServerEntitySleepAccessor s = (ServerEntitySleepAccessor) this.serverEntity;
        if (idle) {
            if (techperf$left > 0) { techperf$left--; techperf$skipped++; ci.cancel(); return; }
            if (techperf$skipped == 0 && s.techperf$path() == InterpolationTracker.NO_OP) {
                int t = s.techperf$tickCount(), n = 0;
                while (n < 40 && !s.techperf$interval().test(t + n)) n++;
                if (n > 0) { techperf$left = n - 1; techperf$skipped = 1; ci.cancel(); return; }
            }
        }
        if (techperf$skipped > 0) { s.techperf$setTickCount(s.techperf$tickCount() + techperf$skipped); techperf$skipped = 0; }
        techperf$left = 0;
    }
}
