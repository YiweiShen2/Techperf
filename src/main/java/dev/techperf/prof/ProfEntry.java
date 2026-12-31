// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.prof;

import net.minecraft.util.profiling.ProfilerFiller;

/** Cached Profiler.get() answer for one thread (see ProfilerGetMixin). Outside the mixin package so target code can use it. */
public record ProfEntry(Thread thread, ProfilerFiller filler, int version) {}
