// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Carpet TIS Addition records which tick stage every dimension is in, at every chunk tick, block event and entity,
 * for its microTiming logger (about 1.5% of a busy server's tick). Nothing reads those stages while microTiming,
 * yeetUpdateSuppressionCrash and the movement / portalCreation loggers are all off, so the bookkeeping is skipped
 * then. Only log and chat text depends on it; gameplay never does.
 * Applied only when Carpet TIS Addition is installed.
 */
@Pseudo
@Mixin(targets = "carpettisaddition.logging.loggers.microtiming.MicroTimingLoggerManager", remap = false)
public abstract class MicroTimingMixin {
    /** Every switch that makes TIS read the tick stage: microTiming, the movement and portalCreation loggers, and
     *  yeetUpdateSuppressionCrash (its chat message names the stage). */
    @Unique private static final VarHandle[] techperf$READERS = techperf$find();
    // Separate static final fields: the JIT folds a static final VarHandle into a plain field read, an array element
    // it can't. Same four switches, read on every call as before.
    @Unique private static final VarHandle techperf$H0 = techperf$READERS == null ? null : techperf$READERS[0];
    @Unique private static final VarHandle techperf$H1 = techperf$READERS == null ? null : techperf$READERS[1];
    @Unique private static final VarHandle techperf$H2 = techperf$READERS == null ? null : techperf$READERS[2];
    @Unique private static final VarHandle techperf$H3 = techperf$READERS == null ? null : techperf$READERS[3];

    @Unique
    private static VarHandle[] techperf$find() {
        if (Boolean.getBoolean("techperf.noMicroTimingSkip")) return null;
        try {
            MethodHandles.Lookup lk = MethodHandles.publicLookup();
            Class<?> s = Class.forName("carpettisaddition.CarpetTISAdditionSettings");
            Class<?> r = Class.forName("carpettisaddition.logging.TISAdditionLoggerRegistry");
            return new VarHandle[] {
                    lk.findStaticVarHandle(s, "microTiming", boolean.class),
                    lk.findStaticVarHandle(s, "yeetUpdateSuppressionCrash", boolean.class),
                    lk.findStaticVarHandle(r, "__movement", boolean.class),
                    lk.findStaticVarHandle(r, "__portalCreation", boolean.class)};
        } catch (Throwable t) { return null; }
    }

    @Unique
    private static boolean techperf$off() {
        if (techperf$H0 == null) return false;
        return !(boolean) techperf$H0.get() && !(boolean) techperf$H1.get() && !(boolean) techperf$H2.get() && !(boolean) techperf$H3.get();
    }

    @Inject(method = {
            "setTickStage(Lcarpettisaddition/logging/loggers/microtiming/enums/TickStage;)V",
            "setTickStage(Lnet/minecraft/world/level/Level;Lcarpettisaddition/logging/loggers/microtiming/enums/TickStage;)V",
            "setTickStageDetail(Lnet/minecraft/world/level/Level;Ljava/lang/String;)V",
            "setSubTickStage(Lnet/minecraft/world/level/Level;Lcarpettisaddition/logging/loggers/microtiming/tickphase/substages/AbstractSubStage;)V",
            "setSubTickStage(Lcarpettisaddition/logging/loggers/microtiming/tickphase/substages/AbstractSubStage;)V"
    }, at = @At("HEAD"), cancellable = true, remap = false, require = 0)
    private static void techperf$skipWhenOff(CallbackInfo ci) {
        if (techperf$off()) ci.cancel();
    }
}
