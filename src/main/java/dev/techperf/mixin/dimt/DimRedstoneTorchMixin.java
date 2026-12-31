// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Redstone torch burnout history is one global WeakHashMap keyed by level. Each level only uses its own entry; the map
 * itself is made safe for several threads (a WeakHashMap tidies itself up on every access).
 */
@Mixin(RedstoneTorchBlock.class)
public abstract class DimRedstoneTorchMixin {
    @Shadow @Final @Mutable private static Map<BlockGetter, List<RedstoneTorchBlock.Toggle>> RECENT_TOGGLES;

    @Inject(method = "<clinit>", at = @At("TAIL"))
    private static void techperf$syncMap(CallbackInfo ci) {
        RECENT_TOGGLES = Collections.synchronizedMap(RECENT_TOGGLES);
    }
}
