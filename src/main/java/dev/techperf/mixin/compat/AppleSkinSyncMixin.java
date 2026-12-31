// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** AppleSkin remembers what it last sent each player in two maps, updated in the player's own tick: let several dimensions do that at once. */
@Pseudo
@Mixin(targets = "squeek.appleskin.network.SyncHandler", remap = false)
public abstract class AppleSkinSyncMixin {
    @Shadow(remap = false) @Final @Mutable private static Map<UUID, Float> lastSaturationLevels;
    @Shadow(remap = false) @Final @Mutable private static Map<UUID, Float> lastExhaustionLevels;

    @Inject(method = "<clinit>", at = @At("TAIL"), remap = false)
    private static void techperf$sharedMaps(CallbackInfo ci) {
        lastSaturationLevels = new ConcurrentHashMap<>(lastSaturationLevels);
        lastExhaustionLevels = new ConcurrentHashMap<>(lastExhaustionLevels);
    }
}
