// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.dim.ModGuards;
import java.util.Map;
import java.util.function.Function;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Vanish caches "may this player see vanished players" in a plain HashMap that is filled while levels tick. With
 * dimension threads two levels can fill it at once, so the map is only touched under a lock. The permission check
 * itself runs outside the lock (it gives the same answer either way), so nothing waits while holding it.
 * Applied only when Vanish is installed; named in intermediary form because Vanish is not on our compile classpath.
 */
@Pseudo
@Mixin(targets = "me.drex.vanish.util.VanishManager", remap = false)
public abstract class VanishManagerMixin {
    @SuppressWarnings({"unchecked", "rawtypes"})
    @WrapOperation(method = "canViewVanished(Lnet/minecraft/server/level/ServerPlayer;)Z", remap = false, require = 0,
            at = @At(value = "INVOKE", target = "Ljava/util/Map;computeIfAbsent(Ljava/lang/Object;Ljava/util/function/Function;)Ljava/lang/Object;", remap = false))
    private static Object techperf$lockCache(Map map, Object key, Function fn, Operation<Object> original) {
        Object v;
        synchronized (ModGuards.VanishGuard.LOCK) { v = map.get(key); }
        if (v != null) return v;
        v = fn.apply(key);
        synchronized (ModGuards.VanishGuard.LOCK) {
            Object had = map.putIfAbsent(key, v);
            return had != null ? had : v;
        }
    }
}
