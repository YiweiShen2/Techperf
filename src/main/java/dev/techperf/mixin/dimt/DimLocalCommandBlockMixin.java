// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BaseCommandBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Marks a command block run whose command only touches its own level (DimThreads.isLocalCommand). */
@Mixin(BaseCommandBlock.class)
public abstract class DimLocalCommandBlockMixin {
    @Shadow public abstract String getCommand();
    @Unique private boolean techperf$local;

    @Inject(method = "performCommand", at = @At("HEAD"))
    private void techperf$begin(ServerLevel level, CallbackInfoReturnable<Boolean> cir) {
        this.techperf$local = DimThreads.beginLocalCommand(level, this.getCommand());
    }

    @Inject(method = "performCommand", at = @At("RETURN"))
    private void techperf$end(ServerLevel level, CallbackInfoReturnable<Boolean> cir) {
        if (this.techperf$local) { this.techperf$local = false; DimThreads.endLocalCommand(); }
    }
}
