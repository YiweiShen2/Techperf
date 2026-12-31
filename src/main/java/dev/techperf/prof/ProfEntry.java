package dev.techperf.prof;

import net.minecraft.util.profiling.ProfilerFiller;

/** Cached Profiler.get() answer for one thread (see ProfilerGetMixin). Outside the mixin package so target code can use it. */
public record ProfEntry(Thread thread, ProfilerFiller filler, int version) {}
