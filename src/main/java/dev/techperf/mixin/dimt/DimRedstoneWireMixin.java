// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.world.level.block.RedstoneWireBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Redstone wire turns its own power off on the one shared block object while it measures its neighbours
 * (getBlockSignal sets the flag false, then true again). With levels on several threads the flag is kept per thread;
 * it is always true between calls, so this is the value vanilla would see. Overlap only starts and ends while no
 * wire is in the middle of that measurement, so switching between the shared field and the per-thread copy is safe.
 */
@Mixin(RedstoneWireBlock.class)
public abstract class DimRedstoneWireMixin {
    @Unique private static final ThreadLocal<boolean[]> TECHPERF$SIGNAL = ThreadLocal.withInitial(() -> new boolean[]{true});

    @Redirect(method = "getBlockSignal", require = 2, at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.PUTFIELD, target = "Lnet/minecraft/world/level/block/RedstoneWireBlock;shouldSignal:Z"))
    private void techperf$set(RedstoneWireBlock self, boolean v) {
        if (DimThreads.concurrentPhase) TECHPERF$SIGNAL.get()[0] = v; else ((DimRedstoneWireAccessor) self).techperf$setShouldSignal(v);
    }

    @Redirect(method = {"getDirectSignal", "getSignal", "isSignalSource"}, require = 3, at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.GETFIELD, target = "Lnet/minecraft/world/level/block/RedstoneWireBlock;shouldSignal:Z"))
    private boolean techperf$get(RedstoneWireBlock self) {
        return DimThreads.concurrentPhase ? TECHPERF$SIGNAL.get()[0] : ((DimRedstoneWireAccessor) self).techperf$shouldSignal();
    }
}
