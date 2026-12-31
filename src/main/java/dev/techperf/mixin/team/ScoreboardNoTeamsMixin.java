// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.team;

import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.Scoreboard;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every push and many AI checks ask each entity for its team, which is a lookup by the entity's UUID string in a map that
 * is locked while dimensions run in parallel. On most servers that map is empty (no entity is on a team). A flag says
 * "the map is empty"; it is cleared before any entity joins a team and set again only after a removal leaves the map
 * really empty, so whenever the flag says empty, the map is empty and the lookup would return null.
 * Off with -Dtechperf.noTeamFastPath.
 */
@Mixin(Scoreboard.class)
public abstract class ScoreboardNoTeamsMixin {
    // Off by default on 26.4: with this overwrite in place, a 960-mob vine-cell test ran 1.6-1.7 ms per tick vs
    // 1.1-1.2 without it (Lithium alone 1.2). Not seen on 1.21.11. Turn on with -Dtechperf.teamFastPath=true.
    @Unique private static final boolean ENABLED = Boolean.getBoolean("techperf.teamFastPath") && !Boolean.getBoolean("techperf.noTeamFastPath");
    @Shadow @Final private Object2ObjectMap<String, PlayerTeam> teamsByPlayer;
    @Unique private volatile boolean techperf$noMembers = true;

    /**
     * @author techperf
     * @reason skip the (locked) map lookup while no entity is on any team; otherwise vanilla
     */
    @Overwrite
    public @Nullable PlayerTeam getPlayersTeam(String name) {
        if (ENABLED && this.techperf$noMembers) return null;
        return this.teamsByPlayer.get(name);
    }

    @Inject(method = "addPlayerToTeam", at = @At("HEAD"))
    private void techperf$joining(String name, PlayerTeam team, CallbackInfoReturnable<Boolean> cir) {
        this.techperf$noMembers = false;
    }

    @Inject(method = {"removePlayerTeam", "removePlayerFromTeam(Ljava/lang/String;Lnet/minecraft/world/scores/PlayerTeam;)V"}, at = @At("RETURN"))
    private void techperf$left(CallbackInfo ci) {
        if (this.teamsByPlayer.isEmpty()) this.techperf$noMembers = true;
    }
}
