// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.util.Verify;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.EntityGetter;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Natural spawning and despawning look for the nearest player thousands of times a tick. Vanilla first asks each player
 * whether it counts (not a spectator, not vanished, ...) and then compares distances. Here the distance comes first, so
 * only a player who would be the new nearest is asked. The question has no side effects and players are visited in the
 * same order, so the same player is found.
 */
@Mixin(EntityGetter.class)
public interface NearestPlayerMixin {
    @Shadow List<? extends Player> players();

    @Inject(method = "getNearestPlayer(DDDDLjava/util/function/Predicate;)Lnet/minecraft/world/entity/player/Player;", at = @At("HEAD"), cancellable = true)
    private void techperf$distanceFirst(double x, double y, double z, double range, Predicate<Entity> predicate, CallbackInfoReturnable<Player> cir) {
        if (predicate == null || !((Object) this instanceof ServerLevel) || !dev.techperf.spawn.SpawnMemo.DISTANCE_FIRST) return;
        List<? extends Player> players = this.players();
        double best = -1.0;
        Player result = null;
        for (int i = 0, n = players.size(); i < n; i++) {
            Player p = players.get(i);
            double d = p.distanceToSqr(x, y, z);
            if ((range < 0.0 || d < range * range) && (best == -1.0 || d < best) && predicate.test(p)) { best = d; result = p; }
        }
        if (Verify.ON) {
            double b = -1.0;
            Player r = null;
            for (Player p : players) {
                if (!predicate.test(p)) continue;
                double d = p.distanceToSqr(x, y, z);
                if ((range < 0.0 || d < range * range) && (b == -1.0 || d < b)) { b = d; r = p; }
            }
            Verify.check("spawn.nearestPlayer", r == result, x + " " + y + " " + z);
        }
        cir.setReturnValue(result);
    }
}
