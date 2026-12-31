// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import dev.techperf.inside.InsideBlocks;
import dev.techperf.util.Verify;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Entity.isInWall (the suffocation check every living mob runs every tick) streams over the blocks of a thin box at
 * eye height and answers true only for a non-air, suffocating block. When every one of those blocks is air the answer
 * is false, so it is given without the stream. Off: -Dtechperf.noInWallAirSkip=true.
 */
@Mixin(Entity.class)
public abstract class InWallAirMixin {
    @Unique private static final boolean ON = !Boolean.getBoolean("techperf.noInWallAirSkip");
    @Unique private static final ThreadLocal<Boolean> INNER = new ThreadLocal<>();
    @Shadow public boolean noPhysics;
    @Shadow private EntityDimensions dimensions;
    /**
     * After the air check fails (eyes in vines, water, leaves...), skip it for 1, 3, 7, ... up to 31 calls and go
     * straight to vanilla, so mobs whose eyes stay in a non-air block don't pay for the check on top of vanilla's.
     * Only decides which path runs; the answer is vanilla's either way. Off: -Dtechperf.noInWallBackoff=true.
     */
    @Unique private static final boolean BACKOFF = !Boolean.getBoolean("techperf.noInWallBackoff");
    @Unique private byte techperf$wallCool, techperf$wallBack;

    @Inject(method = "isInWall", at = @At("HEAD"), cancellable = true)
    private void techperf$airSkip(CallbackInfoReturnable<Boolean> cir) {
        if (!ON || this.noPhysics) return;
        if (this.techperf$wallCool > 0) { this.techperf$wallCool--; return; }
        Entity self = (Entity) (Object) this;
        if (!(self.level() instanceof ServerLevel sl)) return;
        float f = this.dimensions.width() * 0.8F;
        AABB box = AABB.ofSize(self.getEyePosition(), f, 1.0E-6, f);
        if (!InsideBlocks.allAir(sl, box.minX, box.minY, box.minZ, box.maxX, box.maxY, box.maxZ)) {
            if (BACKOFF) { int b = Math.min(this.techperf$wallBack * 2 + 1, 31); this.techperf$wallBack = (byte) b; this.techperf$wallCool = (byte) b; }
            return;
        }
        this.techperf$wallBack = 0;
        if (Verify.ON) {
            if (INNER.get() != null) return;
            INNER.set(Boolean.TRUE);
            try { Verify.check("upkeep.inWallAir", !self.isInWall(), self); } finally { INNER.remove(); }
        }
        cir.setReturnValue(false);
    }
}
