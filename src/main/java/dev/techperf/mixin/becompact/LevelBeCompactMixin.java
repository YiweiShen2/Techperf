// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.becompact;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.becompact.BeCompact;
import java.util.Iterator;
import java.util.List;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** Runs the block entity walk in one pass at the first hasNext() of vanilla's loop, which then sees an empty rest. */
@Mixin(Level.class)
public abstract class LevelBeCompactMixin {
    @Shadow @Final protected List<TickingBlockEntity> blockEntityTickers;

    @WrapOperation(method = "tickBlockEntities", at = @At(value = "INVOKE", target = "Ljava/util/Iterator;hasNext()Z", ordinal = 0), require = 0)
    private boolean techperf$onePass(Iterator<TickingBlockEntity> it, Operation<Boolean> original, @Local(ordinal = 0) boolean runsNormally) {
        if (!BeCompact.ON) return original.call(it);
        BeCompact.run((Level) (Object) this, this.blockEntityTickers, runsNormally);
        return false;
    }
}
