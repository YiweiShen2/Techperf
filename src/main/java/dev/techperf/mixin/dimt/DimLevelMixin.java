// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;
import dev.techperf.dim.*;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.dim.DimThreads;
import java.util.List;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Owner thread of a level, and detection of use from a thread that does not own it. */
@Mixin(Level.class)
public abstract class DimLevelMixin implements DimLevelThread {
    @Shadow @Final @Mutable private Thread thread;

    @Override public void techperf$setThread(Thread t) { this.thread = t; }
    @Override public Thread techperf$thread() { return this.thread; }

    private boolean techperf$foreign() {
        return DimThreads.concurrentPhase && Thread.currentThread() != this.thread && (Object) this instanceof ServerLevel;
    }

    /** Vanilla's own thread check in getBlockEntity (off-thread callers get null): a foreign caller is handled first. */
    @com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "getBlockEntity", at = @At(value = "INVOKE", target = "Ljava/lang/Thread;currentThread()Ljava/lang/Thread;"))
    private Thread techperf$blockEntity(Thread current) {
        if (DimThreads.concurrentPhase && current != this.thread && (Object) this instanceof ServerLevel sl) DimThreads.foreignAccess(sl, "getBlockEntity");
        return current;
    }

    // Entity list queries: argument-only hooks, so nothing is allocated per call.
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "getEntities(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;", at = @At("HEAD"), argsOnly = true)
    private AABB techperf$entities(AABB box) {
        if (techperf$foreign()) DimThreads.foreignAccess((ServerLevel) (Object) this, "getEntities");
        return box;
    }

    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V", at = @At("HEAD"), argsOnly = true)
    private AABB techperf$entities2(AABB box) {
        if (techperf$foreign()) DimThreads.foreignAccess((ServerLevel) (Object) this, "getEntities");
        return box;
    }

    @WrapMethod(method = "getEntity(Ljava/util/UUID;)Lnet/minecraft/world/entity/Entity;")
    private Entity techperf$entityByUuid(UUID uuid, Operation<Entity> original) {
        if (!techperf$foreign()) return original.call(uuid);
        return DimThreads.lookupFromOtherThread((ServerLevel) (Object) this, uuid, () -> original.call(uuid));
    }
}
