// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.world.entity.ai.sensing.Sensor;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Brain sensors share six targeting conditions whose range is set to the follow range of whichever mob last ran a
 * sensor, in any dimension, and later read by any mob. A level running on its own thread keeps its own range once it
 * has set one; reading before setting waits for the earlier levels, then reads the shared conditions as vanilla does.
 * Outside overlap these hooks just return the shared conditions.
 */
@Mixin(Sensor.class)
public abstract class DimSensorMixin {
    @Shadow @Final private static TargetingConditions TARGET_CONDITIONS;
    @Shadow @Final private static TargetingConditions TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING;
    @Shadow @Final private static TargetingConditions ATTACK_TARGET_CONDITIONS;
    @Shadow @Final private static TargetingConditions ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING;
    @Shadow @Final private static TargetingConditions ATTACK_TARGET_CONDITIONS_IGNORE_LINE_OF_SIGHT;
    @Shadow @Final private static TargetingConditions ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_AND_LINE_OF_SIGHT;

    @Unique private static final Object TECHPERF$KEY = new Object();
    @Unique private static final ThreadLocal<TargetingConditions[]> TECHPERF$COPIES = ThreadLocal.withInitial(() -> new TargetingConditions[6]);

    @Unique private static void techperf$setShared(double range) {
        TARGET_CONDITIONS.range(range);
        TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING.range(range);
        ATTACK_TARGET_CONDITIONS.range(range);
        ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING.range(range);
        ATTACK_TARGET_CONDITIONS_IGNORE_LINE_OF_SIGHT.range(range);
        ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_AND_LINE_OF_SIGHT.range(range);
    }

    /** The conditions to use in place of shared: a per-lane copy with the lane's own range, or shared itself. */
    @Unique private static TargetingConditions techperf$pick(TargetingConditions shared, int i) {
        if (!DimThreads.concurrentPhase) return shared;
        Object v = DimThreads.localGet(TECHPERF$KEY);
        if (v == DimThreads.MISSING) return shared;
        TargetingConditions[] c = TECHPERF$COPIES.get();
        if (c[i] == null) c[i] = shared.copy();
        return c[i].range((Double) v);
    }

    @Redirect(method = "updateTargetingConditionRanges", require = 6, at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;range(D)Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private TargetingConditions techperf$range(TargetingConditions tc, double range) {
        if (DimThreads.concurrentPhase && DimThreads.localSet(TECHPERF$KEY, range, (Double r) -> techperf$setShared(r))) return tc;
        return tc.range(range);
    }

    @Redirect(method = "isEntityTargetable", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;TARGET_CONDITIONS:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c0() { return techperf$pick(TARGET_CONDITIONS, 0); }

    @Redirect(method = "isEntityTargetable", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c1() { return techperf$pick(TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING, 1); }

    @Redirect(method = "isEntityAttackable", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;ATTACK_TARGET_CONDITIONS:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c2() { return techperf$pick(ATTACK_TARGET_CONDITIONS, 2); }

    @Redirect(method = "isEntityAttackable", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c3() { return techperf$pick(ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_TESTING, 3); }

    @Redirect(method = "isEntityAttackableIgnoringLineOfSight", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;ATTACK_TARGET_CONDITIONS_IGNORE_LINE_OF_SIGHT:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c4() { return techperf$pick(ATTACK_TARGET_CONDITIONS_IGNORE_LINE_OF_SIGHT, 4); }

    @Redirect(method = "isEntityAttackableIgnoringLineOfSight", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/ai/sensing/Sensor;ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_AND_LINE_OF_SIGHT:Lnet/minecraft/world/entity/ai/targeting/TargetingConditions;"))
    private static TargetingConditions techperf$c5() { return techperf$pick(ATTACK_TARGET_CONDITIONS_IGNORE_INVISIBILITY_AND_LINE_OF_SIGHT, 5); }
}
