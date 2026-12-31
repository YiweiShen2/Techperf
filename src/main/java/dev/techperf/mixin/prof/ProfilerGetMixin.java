// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.prof;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.util.profiling.ProfilerFiller;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Profiler.get() is called several times per mob per tick and is a ThreadLocal lookup each time; on a modded server the
 * thread-local table is crowded and lookups probe. For a thread its answer is always "that thread's ACTIVE filler, else
 * the default filler", and ACTIVE only changes in startUsing/stopUsing on that same thread. So the answer is kept per
 * thread in a 16-slot table and dropped (by a version bump) whenever any thread starts or stops a profiler.
 * Off: -Dtechperf.noProfilerGetCache=true.
 */
@Mixin(Profiler.class)
public abstract class ProfilerGetMixin {
    @Shadow @Final private static ThreadLocal<ProfilerFiller> ACTIVE;
    @Shadow @Final private static AtomicInteger ACTIVE_COUNT;
    @Shadow private static ProfilerFiller getDefaultFiller() { throw new AssertionError(); }

    @Unique private static final boolean ON = !Boolean.getBoolean("techperf.noProfilerGetCache");
    @Unique private static volatile int techperf$version;
    @Unique private static final Object[] techperf$tab = new Object[16];

    @Inject(method = {"startUsing", "stopUsing"}, at = {@At("HEAD"), @At("RETURN")})
    private static void techperf$changed(CallbackInfo ci) { techperf$version++; }

    /**
     * @author techperf
     * @reason per-thread answer cache in front of the ThreadLocal (same answer, see class comment)
     */
    @Overwrite
    public static ProfilerFiller get() {
        if (!ON) return ACTIVE_COUNT.get() == 0 ? getDefaultFiller() : Objects.requireNonNullElseGet(ACTIVE.get(), ProfilerGetMixin::getDefaultFiller);
        Thread t = Thread.currentThread();
        int v = techperf$version;
        int h = (int) t.threadId() & 15;
        Object o = techperf$tab[h];
        if (o instanceof dev.techperf.prof.ProfEntry e && e.thread() == t && e.version() == v) return e.filler();
        ProfilerFiller f = ACTIVE_COUNT.get() == 0 ? getDefaultFiller() : Objects.requireNonNullElseGet(ACTIVE.get(), ProfilerGetMixin::getDefaultFiller);
        techperf$tab[h] = new dev.techperf.prof.ProfEntry(t, f, v);
        return f;
    }
}
