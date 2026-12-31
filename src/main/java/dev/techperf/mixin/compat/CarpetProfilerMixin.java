// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;

/**
 * Carpet's /profile adds every measured section to server-wide tables. The adds only need to happen one at a time, their
 * order does not matter, so a lock is enough and the profile shows the server as it really runs.
 */
@Pseudo
@Mixin(targets = "carpet.utils.CarpetProfiler", remap = false)
public abstract class CarpetProfilerMixin {
    @Unique private static final Object techperf$LOCK = new Object();

    @WrapMethod(method = {"end_current_section", "end_current_entity_section"}, remap = false)
    private static void techperf$profilerLock(@org.spongepowered.asm.mixin.injection.Coerce Object token, Operation<Void> original) {
        if (token == null) return;      // both methods do nothing without a token
        synchronized (techperf$LOCK) { original.call(token); }
    }
}
