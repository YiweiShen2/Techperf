// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Balm's lookups for hoppers and pipes set a flag while they run, so that they don't call themselves. There is one flag
 * for all dimensions; with dimension threads, a lookup in one dimension would find nothing while another one runs.
 * This gives every thread its own flag.
 */
@Pseudo
@Mixin(targets = {"net.blay09.mods.balm.fabric.internal.FabricBalm$1", "net.blay09.mods.balm.fabric.internal.FabricBalm$2",
        "net.blay09.mods.balm.fabric.internal.FabricBalm$3", "net.blay09.mods.balm.fabric.internal.FabricBalm$4"}, remap = false)
public abstract class BalmLookupMixin {
    @Unique private final ThreadLocal<Boolean> techperf$running = ThreadLocal.withInitial(() -> false);

    @WrapOperation(method = "find*", remap = false, require = 0, at = @At(value = "FIELD", target = "*:Z", opcode = Opcodes.GETFIELD))
    private boolean techperf$isRunning(@org.spongepowered.asm.mixin.injection.Coerce Object self, Operation<Boolean> original) { return this.techperf$running.get(); }

    @WrapOperation(method = "find*", remap = false, require = 0, at = @At(value = "FIELD", target = "*:Z", opcode = Opcodes.PUTFIELD))
    private void techperf$setRunning(@org.spongepowered.asm.mixin.injection.Coerce Object self, boolean running, Operation<Void> original) { this.techperf$running.set(running); }
}
