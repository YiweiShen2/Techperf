// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.dim.DimThreads;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.numbers.NumberFormat;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.scores.DisplaySlot;
import net.minecraft.world.scores.Objective;
import net.minecraft.world.scores.PlayerScoreEntry;
import net.minecraft.world.scores.PlayerTeam;
import net.minecraft.world.scores.ReadOnlyScoreInfo;
import net.minecraft.world.scores.ScoreAccess;
import net.minecraft.world.scores.ScoreHolder;
import net.minecraft.world.scores.Scoreboard;
import net.minecraft.world.scores.criteria.ObjectiveCriteria;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import it.unimi.dsi.fastutil.objects.Object2ObjectMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The scoreboard is shared by all levels. From a level running on its own thread, every read of scores and every
 * change is a shared operation (it waits until the earlier levels are done). The one read that stays concurrent is a
 * team lookup (entity.getTeam(), used by mob targeting), which only needs the map to be consistent: while levels
 * overlap, team lookups and team membership changes are done under a lock.
 */
@Mixin(Scoreboard.class)
public abstract class DimScoreboardMixin {
    @Shadow @Final private Reference2ObjectMap<ObjectiveCriteria, List<Objective>> objectivesByCriteria;
    @Shadow @Final @org.spongepowered.asm.mixin.Mutable private Map<String, Object> playerScores;
    @Shadow @Final @org.spongepowered.asm.mixin.Mutable private Object2ObjectMap<String, PlayerTeam> teamsByPlayer;

    /** With dimension threading on, the two maps a level may read while another changes them are made thread-safe. */
    @org.spongepowered.asm.mixin.injection.Inject(method = "<init>", at = @At("TAIL"))
    private void techperf$threadSafeMaps(org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        this.teamsByPlayer = it.unimi.dsi.fastutil.objects.Object2ObjectMaps.synchronize(this.teamsByPlayer, this);
        this.playerScores = java.util.Collections.synchronizedMap(this.playerScores);
    }

    private static void techperf$shared() { if (DimThreads.RELAXED_SCORE.get() == null) DimThreads.shared("scoreboard"); }

    // ---- team membership: changes are locked while levels overlap (team lookups use the synchronized map) ----

    @WrapMethod(method = "addPlayerToTeam")
    private boolean techperf$addPlayerToTeam(String name, PlayerTeam team, Operation<Boolean> original) {
        if (!DimThreads.concurrentPhase) return original.call(name, team);
        techperf$shared();
        synchronized (this) { return original.call(name, team); }
    }

    @WrapMethod(method = "removePlayerFromTeam(Ljava/lang/String;)Z")
    private boolean techperf$removePlayerFromTeam(String name, Operation<Boolean> original) {
        if (!DimThreads.concurrentPhase) return original.call(name);
        boolean has;
        synchronized (this) { has = this.teamsByPlayer.containsKey(name); }
        if (has) techperf$shared();   // never wait while holding the lock
        synchronized (this) { return original.call(name); }
    }

    @WrapMethod(method = "removePlayerFromTeam(Ljava/lang/String;Lnet/minecraft/world/scores/PlayerTeam;)V")
    private void techperf$removePlayerFromTeam2(String name, PlayerTeam team, Operation<Void> original) {
        if (!DimThreads.concurrentPhase) { original.call(name, team); return; }
        techperf$shared();
        synchronized (this) { original.call(name, team); }
    }

    @WrapMethod(method = "removePlayerTeam")
    private void techperf$removePlayerTeam(PlayerTeam team, Operation<Void> original) {
        if (!DimThreads.concurrentPhase) { original.call(team); return; }
        techperf$shared();
        synchronized (this) { original.call(team); }
    }

    @WrapMethod(method = "entityRemoved")
    private void techperf$entityRemoved(Entity e, Operation<Void> original) {
        if (!DimThreads.concurrentPhase) { original.call(e); return; }
        String name = e.getScoreboardName();
        boolean has;
        synchronized (this) { has = this.teamsByPlayer.containsKey(name) || this.playerScores.containsKey(name); }
        if (!has) return;             // vanilla would remove nothing (no scores, no team)
        techperf$shared();            // never wait while holding the lock
        synchronized (this) { original.call(e); }
    }

    // ---- scores and objectives: shared operations ----
    @WrapMethod(method = "forAllObjectives")
    private void techperf$forAllObjectives(ObjectiveCriteria c, ScoreHolder h, Consumer<ScoreAccess> f, Operation<Void> original) {
        // Fast mode: a player's own stat scores (play time, damage dealt...) updated from the dimension the player is
        // in only touch that player's entries, so they run under the scoreboard lock instead of waiting.
        if (DimThreads.fast && DimThreads.inConcurrentLane() && h instanceof net.minecraft.server.level.ServerPlayer p
                && DimThreads.laneOwns(p.level())) {
            DimThreads.RELAXED_SCORE.set(Boolean.TRUE);
            try { synchronized (this) { original.call(c, h, f); } }
            finally { DimThreads.RELAXED_SCORE.remove(); }
            DimThreads.relaxedScores++;
            return;
        }
        if (DimThreads.concurrentPhase) {
            List<Objective> l;
            synchronized (this) { l = this.objectivesByCriteria.get(c); }
            if (l != null && !l.isEmpty()) techperf$shared();
        }
        original.call(c, h, f);
    }

    @WrapMethod(method = "getOrCreatePlayerScore(Lnet/minecraft/world/scores/ScoreHolder;Lnet/minecraft/world/scores/Objective;Z)Lnet/minecraft/world/scores/ScoreAccess;")
    private ScoreAccess techperf$getOrCreate(ScoreHolder h, Objective o, boolean ro, Operation<ScoreAccess> original) {
        if (DimThreads.RELAXED_SCORE.get() == null) techperf$shared();
        return original.call(h, o, ro);
    }

    @WrapMethod(method = "getPlayerScoreInfo")
    private ReadOnlyScoreInfo techperf$scoreInfo(ScoreHolder h, Objective o, Operation<ReadOnlyScoreInfo> original) { techperf$shared(); return original.call(h, o); }

    @WrapMethod(method = "listPlayerScores(Lnet/minecraft/world/scores/Objective;)Ljava/util/Collection;")
    private Collection<PlayerScoreEntry> techperf$list1(Objective o, Operation<Collection<PlayerScoreEntry>> original) { techperf$shared(); return original.call(o); }

    @WrapMethod(method = "listPlayerScores(Lnet/minecraft/world/scores/ScoreHolder;)Lit/unimi/dsi/fastutil/objects/Object2IntMap;")
    private Object2IntMap<Objective> techperf$list2(ScoreHolder h, Operation<Object2IntMap<Objective>> original) { techperf$shared(); return original.call(h); }

    @WrapMethod(method = "resetAllPlayerScores")
    private void techperf$resetAll(ScoreHolder h, Operation<Void> original) { techperf$shared(); original.call(h); }

    @WrapMethod(method = "resetSinglePlayerScore")
    private void techperf$resetOne(ScoreHolder h, Objective o, Operation<Void> original) { techperf$shared(); original.call(h, o); }

    @WrapMethod(method = "addObjective")
    private Objective techperf$addObjective(String n, ObjectiveCriteria c, Component d, ObjectiveCriteria.RenderType r, boolean a, NumberFormat f, Operation<Objective> original) {
        techperf$shared();
        if (!DimThreads.concurrentPhase) return original.call(n, c, d, r, a, f);
        synchronized (this) { return original.call(n, c, d, r, a, f); }
    }

    @WrapMethod(method = "removeObjective")
    private void techperf$removeObjective(Objective o, Operation<Void> original) {
        techperf$shared();
        if (!DimThreads.concurrentPhase) { original.call(o); return; }
        synchronized (this) { original.call(o); }
    }

    @WrapMethod(method = "setDisplayObjective")
    private void techperf$display(DisplaySlot s, Objective o, Operation<Void> original) { techperf$shared(); original.call(s, o); }

    @WrapMethod(method = "addPlayerTeam")
    private PlayerTeam techperf$addTeam(String n, Operation<PlayerTeam> original) { techperf$shared(); return original.call(n); }
}
