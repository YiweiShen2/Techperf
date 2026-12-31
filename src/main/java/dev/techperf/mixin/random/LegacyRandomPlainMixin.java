// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.random;

import java.util.concurrent.atomic.AtomicLong;
import net.minecraft.world.level.levelgen.LegacyRandomSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Vanilla advances the seed with an atomic compare-and-set, only to detect two threads drawing at the same moment (it
 * then crashes). A plain write gives the same numbers without the locked instruction. What is lost is only that crash.
 * Off switch: -Dtechperf.noPlainRandom=true.
 */
@Mixin(LegacyRandomSource.class)
public abstract class LegacyRandomPlainMixin {
    private static final boolean ON = !Boolean.getBoolean("techperf.noPlainRandom");

    @Redirect(method = "next", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/atomic/AtomicLong;compareAndSet(JJ)Z"))
    private boolean techperf$plainSet(AtomicLong seed, long expected, long value) {
        if (!ON) return seed.compareAndSet(expected, value);
        seed.setPlain(value);
        return true;
    }
}
