// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import dev.techperf.push.PushMemo;
import net.minecraft.world.scores.Scoreboard;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** getTeam() is memoized for the cramming lookup: any team membership change drops every memo. */
@Mixin(Scoreboard.class)
public class ScoreboardMemoMixin {
    @Inject(method = {"removePlayerTeam", "removePlayerFromTeam(Ljava/lang/String;Lnet/minecraft/world/scores/PlayerTeam;)V"}, at = {@At("HEAD"), @At("RETURN")})
    private void techperf$teamsChanged(CallbackInfo ci) { PushMemo.bump(); }

    @Inject(method = "addPlayerToTeam", at = {@At("HEAD"), @At("RETURN")})
    private void techperf$teamsChanged2(CallbackInfoReturnable<Boolean> cir) { PushMemo.bump(); }
}
