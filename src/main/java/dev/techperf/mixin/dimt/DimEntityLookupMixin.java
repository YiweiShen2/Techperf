// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;
import dev.techperf.dim.*;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import java.util.Set;
import java.util.UUID;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/**
 * While its level ticks on its own thread, changes to the UUID lookup are made under a lock and the UUIDs recorded, so
 * that another thread can still tell what the lookup held at the start of the tick.
 */
@Mixin(EntityLookup.class)
public abstract class DimEntityLookupMixin<T extends EntityAccess> implements DimEntityLookup {
    @Unique private volatile Set<UUID> techperf$log;

    @Override public Set<UUID> techperf$log() { return this.techperf$log; }
    @Override public void techperf$setLog(Set<UUID> log) { this.techperf$log = log; }

    @WrapMethod(method = "add")
    private void techperf$add(T e, Operation<Void> original) {
        Set<UUID> log = this.techperf$log;
        if (log == null) { original.call(e); return; }
        dev.techperf.dim.DimThreads.entityAdded(e.getUUID());
        synchronized (this) { log.add(e.getUUID()); original.call(e); }
    }

    @WrapMethod(method = "remove")
    private void techperf$remove(T e, Operation<Void> original) {
        Set<UUID> log = this.techperf$log;
        if (log == null) { original.call(e); return; }
        synchronized (this) { log.add(e.getUUID()); original.call(e); }
    }
}
