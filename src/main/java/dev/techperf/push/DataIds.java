// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import net.minecraft.network.syncher.EntityDataAccessor;

/** Synched data keys read by the push memo (lazy: the accessors are mixins). Outside the mixin package. */
public final class DataIds {
    private DataIds() {}
    private static EntityDataAccessor<?> health, flags, sleep;
    public static EntityDataAccessor<?> health() { EntityDataAccessor<?> h = health; if (h == null) health = h = dev.techperf.mixin.push.LivingDataIdsAccessor.techperf$healthId(); return h; }
    public static EntityDataAccessor<?> sleep() { EntityDataAccessor<?> s = sleep; if (s == null) sleep = s = dev.techperf.mixin.push.LivingDataIdsAccessor.techperf$sleepingPosId(); return s; }
    public static EntityDataAccessor<?> flags() { EntityDataAccessor<?> f = flags; if (f == null) flags = f = dev.techperf.mixin.push.EntityDataIdsAccessor.techperf$flagsId(); return f; }
}
