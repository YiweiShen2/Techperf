// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.dim.DimThreads;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Entity ids come from one global counter (26.4: drawn in ServerLevel.getNextEntityId, which skips ids this level
 * already uses), so the order of creation across levels must stay vanilla's.
 */
@Mixin(ServerLevel.class)
public abstract class DimEntityIdMixin {
    @Inject(method = "getNextEntityId", at = @At("HEAD"))
    private void techperf$entityId(CallbackInfoReturnable<Integer> cir) { if (!DimThreads.relaxedIds) DimThreads.shared("entityId"); }

    @WrapOperation(method = "getNextEntityId", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/atomic/AtomicInteger;incrementAndGet()I"))
    private int techperf$nextId(AtomicInteger counter, Operation<Integer> original) {
        return DimThreads.relaxedIds ? DimThreads.nextEntityId(counter) : original.call(counter);
    }
}
