// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.ticking;

import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.ticking.TickMask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(ServerLevel.class)
public abstract class ServerLevelTickMaskMixin {
    // ordinal 3 = the section index (after randomTickSpeed, minBlockX, minBlockZ). A wrong ordinal is caught by the
    // identity check in TickMask, which then asks the section directly.
    @Redirect(method = "tickChunk", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunkSection;isRandomlyTicking()Z"))
    private boolean techperf$maskedTicking(LevelChunkSection s, LevelChunk chunk, int speed, @Local(ordinal = 3) int idx) {
        return TickMask.isRandomlyTicking(s, chunk, idx);
    }
}
