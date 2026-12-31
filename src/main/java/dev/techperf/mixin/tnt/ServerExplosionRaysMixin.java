// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tnt;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.tnt.ExplosionRays;
import dev.techperf.util.Verify;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

/** Parallel explosion rays; see {@link ExplosionRays} for why the result is identical. Runs outside every other mixin. */
@Mixin(value = ServerExplosion.class, priority = 2000)
public abstract class ServerExplosionRaysMixin {
    @Shadow @Final private ServerLevel level;
    @Shadow @Final private Vec3 center;
    @Shadow @Final private float radius;
    @Shadow @Final @Nullable private Entity source;
    @Shadow @Final private ExplosionDamageCalculator damageCalculator;

    @WrapMethod(method = "calculateExplodedPositions")
    private List<BlockPos> techperf$parallelRays(Operation<List<BlockPos>> original) {
        ServerExplosion self = (ServerExplosion) (Object) this;
        ExplosionRays.Plan plan = ExplosionRays.prepare(self, level, damageCalculator, source, center, radius);
        if (plan == null || ExplosionRays.TIME_ORIGINAL) {
            if (ExplosionRays.STATS) ExplosionRays.fallbacks.incrementAndGet();
            long t0 = ExplosionRays.STATS ? System.nanoTime() : 0;
            List<BlockPos> r = original.call();
            if (ExplosionRays.STATS) ExplosionRays.origNanos.addAndGet(System.nanoTime() - t0);
            return r;
        }
        if (Verify.ON) {
            ExplosionRays.verifyFastDraw(level.getRandom());
            ExplosionRays.Recorder rec = new ExplosionRays.Recorder();
            rec.target = level.getRandom();
            ExplosionRays.Recorder.CURRENT.set(rec);
            List<BlockPos> out;
            try { out = original.call(); } finally { ExplosionRays.Recorder.CURRENT.remove(); }
            LongOpenHashSet exploded = ExplosionRays.lithiumExploded(self);
            ExplosionRays.verify(plan, out, rec, exploded);
            return out;
        }
        long t0 = ExplosionRays.STATS ? System.nanoTime() : 0;
        ExplosionRays.drawRandom(plan, level.getRandom());
        List<BlockPos> r = ExplosionRays.SERIAL ? ExplosionRays.runSerial(plan) : ExplosionRays.run(plan);
        if (ExplosionRays.STATS) ExplosionRays.oursNanos.addAndGet(System.nanoTime() - t0);
        return r;
    }
}
