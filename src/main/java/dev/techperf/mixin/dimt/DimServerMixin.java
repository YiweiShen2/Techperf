// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import java.util.function.BooleanSupplier;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Ticks levels through DimThreads, and makes looking up levels and server-wide data a shared operation.
 * 26.4: levels no longer sync time one by one in tickChildren (the server syncs every 20 ticks before the levels),
 * and maps, loot random sequences, weather and clocks are server-wide.
 */
@Mixin(MinecraftServer.class)
public abstract class DimServerMixin implements DimThreads.ServerHooks {
    @Override public void techperf$synchronizeTime(ServerLevel level) {}

    @Inject(method = "<init>", at = @At("TAIL"))
    private void techperf$readMods(CallbackInfo ci) { if (DimThreads.on) dev.techperf.compat.ModReading.start(); }

    @Redirect(method = "tickChildren", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"))
    private void techperf$tickLevel(ServerLevel level, BooleanSupplier hasTime) {
        DimThreads.tickLevel((MinecraftServer) (Object) this, level, hasTime);
    }

    @Inject(method = "getLevel", at = @At("HEAD"))
    private void techperf$getLevel(ResourceKey<Level> key, CallbackInfoReturnable<ServerLevel> cir) {
        if (DimThreads.laneLooksUpItself(key)) return;     // a dimension asking for itself touches nothing else
        DimThreads.shared("getLevel");
    }

    @Inject(method = "getAllLevels", at = @At("HEAD"))
    private void techperf$getAllLevels(CallbackInfoReturnable<Iterable<ServerLevel>> cir) { DimThreads.shared("getAllLevels"); }

    @Inject(method = "overworld", at = @At("HEAD"))
    private void techperf$overworld(CallbackInfoReturnable<ServerLevel> cir) { DimThreads.shared("overworld"); }

    /** Server-wide saved data: maps (ids and contents) and anything else stored there. */
    @Inject(method = "getDataStorage", at = @At("HEAD"))
    private void techperf$dataStorage(CallbackInfoReturnable<?> cir) { DimThreads.shared("serverData"); }

    @Inject(method = "getRandomSequence", at = @At("HEAD"), cancellable = true)
    private void techperf$randomSequence(Identifier id, CallbackInfoReturnable<RandomSource> cir) {
        RandomSource own = DimThreads.laneRandomSequence();
        if (own != null) { cir.setReturnValue(own); return; }
        DimThreads.shared("randomSequence");
    }

    @Inject(method = "getRandomSequences", at = @At("HEAD"))
    private void techperf$randomSequences(CallbackInfoReturnable<?> cir) { DimThreads.shared("randomSequence"); }

    @Inject(method = "getScheduledEvents", at = @At("HEAD"))
    private void techperf$scheduled(CallbackInfoReturnable<?> cir) { DimThreads.shared("scheduledEvents"); }
}
