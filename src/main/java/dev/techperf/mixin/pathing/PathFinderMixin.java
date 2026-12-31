// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pathing;

import dev.techperf.pathing.LevelPathCacheHolder;
import dev.techperf.pathing.PathProfile;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.sniffer.Sniffer;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Repeated identical searches: a mob that stands still and keeps asking for a path to the same targets (mobs
 * in cells) gets exactly the same A* result while no block in the search
 * region changed. Villagers are left out and always run the full search. A* reads only blocks and the mob state captured in the key, so a copy of the last result is identical.
 */
@Mixin(PathFinder.class)
public abstract class PathFinderMixin {
    @Shadow private int maxVisitedNodes;
    @Shadow @Final private NodeEvaluator nodeEvaluator;
    @Shadow private BooleanSupplier captureDebug;


    @Unique private static final int SLOTS = 4;
    @Unique private final dev.techperf.pathing.PathKey[] techperf$keys = new dev.techperf.pathing.PathKey[SLOTS];
    @Unique private final long[] techperf$stamps = new long[SLOTS];
    @Unique private final Path[] techperf$paths = new Path[SLOTS];
    @Unique private int techperf$next;
    @Unique private dev.techperf.pathing.PathKey techperf$pendingKey;
    @Unique private long techperf$pendingStamp;
    @Unique private Path techperf$verifyExpect;

    @Unique
    private static Path techperf$copy(Path p) {
        List<Node> nodes = new ArrayList<>(p.getNodeCount());
        for (int i = 0; i < p.getNodeCount(); i++) {
            Node n = p.getNode(i);
            nodes.add(n.cloneAndMove(n.x, n.y, n.z));
        }
        return new Path(nodes, p.getTarget(), p.canReach());
    }

    @Unique
    private static boolean techperf$same(Path a, Path b) {
        if (a == null || b == null) return a == b;
        if (a.getNodeCount() != b.getNodeCount() || !a.getTarget().equals(b.getTarget()) || a.canReach() != b.canReach()) return false;
        for (int i = 0; i < a.getNodeCount(); i++) {
            Node x = a.getNode(i), y = b.getNode(i);
            if (x.x != y.x || x.y != y.y || x.z != y.z || x.type != y.type || x.costMalus != y.costMalus
                || x.walkedDistance != y.walkedDistance || x.closed != y.closed || x.g != y.g || x.h != y.h || x.f != y.f) return false;
        }
        return true;
    }

    @Inject(method = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At("HEAD"), cancellable = true)
    private void techperf$memoHead(PathNavigationRegion region, Mob mob, Set<BlockPos> targets, float range, int accuracy, float mult,
                                   CallbackInfoReturnable<Path> cir) {
        this.techperf$pendingKey = null;
        this.techperf$verifyExpect = null;
        if (!PathProfile.MEMO || this.nodeEvaluator.getClass() != WalkNodeEvaluator.class || mob instanceof Sniffer || mob instanceof AbstractVillager
            || !(mob.level() instanceof ServerLevel sl) || this.captureDebug.getAsBoolean()) return;
        int w = Mth.floor(mob.getBbWidth() + 1.0F), h = Mth.floor(mob.getBbHeight() + 1.0F);
        int prof = PathProfile.of(mob, w, h, w, this.nodeEvaluator.canPassDoors(), this.nodeEvaluator.canOpenDoors());
        if (prof < 0) return;
        PathNavigationRegionAccessor acc = (PathNavigationRegionAccessor) region;
        ChunkAccess[][] ch = acc.techperf$chunks();
        int rw = ch.length, rd = rw > 0 ? ch[0].length : 0;
        AABB bb = mob.getBoundingBox();
        dev.techperf.pathing.PathKey key = new dev.techperf.pathing.PathKey(mob.getId(), mob.getType(), mob.getX(), mob.getY(), mob.getZ(), bb.minX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ,
            mob.onGround(), mob.isInWater(), mob.maxUpStep(), mob.getMaxFallDistance(), prof,
            this.nodeEvaluator.canPassDoors(), this.nodeEvaluator.canOpenDoors(), this.nodeEvaluator.canFloat(), this.nodeEvaluator.canWalkOverFences(),
            new ArrayList<>(targets), range, accuracy, mult, this.maxVisitedNodes,
            acc.techperf$centerX(), acc.techperf$centerZ(), rw, rd);
        long stamp = ((LevelPathCacheHolder) sl).techperf$pathCache().epochs.columnStamp(
            acc.techperf$centerX(), acc.techperf$centerZ(), acc.techperf$centerX() + rw - 1, acc.techperf$centerZ() + rd - 1);
        this.techperf$pendingKey = key;
        this.techperf$pendingStamp = stamp;
        int hit = -1;
        for (int i = 0; i < SLOTS; i++) {
            if (this.techperf$paths[i] != null && this.techperf$stamps[i] == stamp && key.equals(this.techperf$keys[i])) { hit = i; break; }
        }
        if (hit >= 0) {
            Path p = techperf$copy(this.techperf$paths[hit]);
            if (Verify.ON) {
                this.techperf$verifyExpect = p; // let vanilla run, compare at RETURN
            } else {
                this.techperf$pendingKey = null;
                cir.setReturnValue(p);
            }
        }
    }

    @Inject(method = "findPath(Lnet/minecraft/world/level/PathNavigationRegion;Lnet/minecraft/world/entity/Mob;Ljava/util/Set;FIF)Lnet/minecraft/world/level/pathfinder/Path;",
        at = @At("RETURN"))
    private void techperf$memoStore(PathNavigationRegion region, Mob mob, Set<BlockPos> targets, float range, int accuracy, float mult,
                                    CallbackInfoReturnable<Path> cir) {
        dev.techperf.pathing.PathKey key = this.techperf$pendingKey;
        if (key == null) return;
        this.techperf$pendingKey = null;
        Path result = cir.getReturnValue();
        if (this.techperf$verifyExpect != null) {
            Verify.check("path.memo", techperf$same(this.techperf$verifyExpect, result), mob);
            this.techperf$verifyExpect = null;
        }
        if (result == null) return;
        int slot = -1;
        for (int i = 0; i < SLOTS; i++) if (key.equals(this.techperf$keys[i])) { slot = i; break; }
        if (slot < 0) { slot = this.techperf$next; this.techperf$next = (slot + 1) % SLOTS; }
        this.techperf$keys[slot] = key;
        this.techperf$stamps[slot] = this.techperf$pendingStamp;
        this.techperf$paths[slot] = techperf$copy(result);
    }
}
