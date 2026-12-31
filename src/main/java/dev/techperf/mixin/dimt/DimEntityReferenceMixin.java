// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;
import dev.techperf.dim.*;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.datafixers.util.Either;
import dev.techperf.dim.DimThreads;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityReference;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.UniquelyIdentifyable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Owners, targets and other remembered entities can be in another level (a player who went through a portal). Reading
 * such an entity is a shared operation; doing it from the server thread while that level runs elsewhere is caught.
 */
@Mixin(EntityReference.class)
public abstract class DimEntityReferenceMixin<T extends UniquelyIdentifyable> {
    @Shadow private Either<UUID, T> entity;

    @WrapMethod(method = "getEntity(Lnet/minecraft/world/level/Level;Ljava/lang/Class;)Lnet/minecraft/world/level/entity/UniquelyIdentifyable;")
    private T techperf$getEntity(Level level, Class<T> cls, Operation<T> original) {
        if (DimThreads.relaxedOwners && DimThreads.concurrentPhase && level instanceof ServerLevel sl) {
            UUID u = this.entity.map(id -> id, UniquelyIdentifyable::getUUID);
            net.minecraft.server.level.ServerPlayer p = sl.getServer().getPlayerList().getPlayer(u);
            if (p != null && p.level() != level && !p.isRemoved()) {
                DimThreads.relaxedOwnerLookups++;
                return cls.isInstance(p) ? cls.cast(p) : null;
            }
        }
        if (!DimThreads.concurrentPhase) {
            T r0 = original.call(level, cls);
            if (r0 instanceof Entity e && e.level() != level) DimThreads.noteCrossLookup(level, e);
            return r0;
        }
        var cached = this.entity.right();
        if (cached.isPresent() && cached.get() instanceof Entity e && e.level() != level) DimThreads.shared("crossLevelEntity");
        T r = original.call(level, cls);
        if (r instanceof Entity e && e.level() != level && e.level() instanceof ServerLevel other) {
            if (DimThreads.inConcurrentLane()) {
                DimThreads.shared("crossLevelEntity");
                r = original.call(level, cls);
            } else if (Thread.currentThread() != ((DimLevelThread) other).techperf$thread()) {
                DimThreads.foreignAccess(other, "crossLevelEntity");
            }
        }
        return r;
    }
}
