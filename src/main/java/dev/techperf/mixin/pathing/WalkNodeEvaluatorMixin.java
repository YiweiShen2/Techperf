// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.pathing;

import dev.techperf.util.LongDoubleCache;
import dev.techperf.util.LongObjCache;
import dev.techperf.util.Verify;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.PathNavigationRegion;
import net.minecraft.world.level.pathfinder.NodeEvaluator;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import dev.techperf.pathing.LevelPathCacheHolder;
import dev.techperf.pathing.PathProfile;
import dev.techperf.pathing.SharedPathTypeCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Per-search memoization inside one A* run. Within a single findPath call the world cannot change
 * (pathfinding is synchronous), so caching pure lookups returns exactly what vanilla would compute.
 *  - getFloorLevel(pos): vanilla recomputes it for every neighbour expansion (each block is a neighbour of up to 8 nodes).
 *  - getCachedPathType: same semantics as vanilla's Long2ObjectOpenHashMap.computeIfAbsent, without boxing or lambdas.
 */
@Mixin(WalkNodeEvaluator.class)
public abstract class WalkNodeEvaluatorMixin extends NodeEvaluator {
    @Shadow public abstract PathType getPathTypeOfMob(PathfindingContext ctx, int x, int y, int z, Mob mob);

    @Unique private final LongDoubleCache techperf$floor = new LongDoubleCache(1024);
    @Unique private final LongObjCache<PathType> techperf$types = new LongObjCache<>(1024);
    @Unique private SharedPathTypeCache techperf$shared;
    @Unique private int techperf$profile = -1;
    @Unique private long techperf$search;
    @Unique private int techperf$rx, techperf$rz;
    @Unique private ChunkAccess[][] techperf$chunks;
    @Unique private boolean techperf$sawRail;
    @Unique private double techperf$jump = Double.NaN;

    @Inject(method = "prepare", at = @At("HEAD"))
    private void techperf$prepare(PathNavigationRegion region, Mob mob, CallbackInfo ci) {
        this.techperf$floor.clear();
        this.techperf$types.clear();
        this.techperf$shared = null;
        this.techperf$profile = -1;
        this.techperf$jump = Double.NaN;
    }

    @Inject(method = "prepare", at = @At("TAIL"))
    private void techperf$prepareShared(PathNavigationRegion region, Mob mob, CallbackInfo ci) {
        // Only plain WalkNodeEvaluator: subclasses override the path type logic.
        if (!PathProfile.SHARED || (Object) this.getClass() != WalkNodeEvaluator.class || !(mob.level() instanceof ServerLevel sl)) return;
        int prof = PathProfile.of(mob, this.entityWidth, this.entityHeight, this.entityDepth, this.canPassDoors(), this.canOpenDoors());
        if (prof < 0) return;
        PathNavigationRegionAccessor acc = (PathNavigationRegionAccessor) region;
        this.techperf$rx = acc.techperf$centerX();
        this.techperf$rz = acc.techperf$centerZ();
        this.techperf$chunks = acc.techperf$chunks();
        this.techperf$shared = ((LevelPathCacheHolder) sl).techperf$pathCache();
        this.techperf$search = this.techperf$shared.nextSearch();
        this.techperf$profile = prof;
    }

    /** True when every block getPathTypeOfMob(x,y,z) can read lies in a chunk the region actually holds. */
    @Unique
    private boolean techperf$footprintInRegion(int x, int z) {
        int cx0 = ((x - 1) >> 4) - this.techperf$rx, cx1 = ((x + this.entityWidth) >> 4) - this.techperf$rx;
        int cz0 = ((z - 1) >> 4) - this.techperf$rz, cz1 = ((z + this.entityDepth) >> 4) - this.techperf$rz;
        ChunkAccess[][] c = this.techperf$chunks;
        if (cx0 < 0 || cz0 < 0 || cx1 >= c.length) return false;
        for (int i = cx0; i <= cx1; i++) {
            ChunkAccess[] col = c[i];
            if (cz1 >= col.length) return false;
            for (int j = cz0; j <= cz1; j++) if (col[j] == null) return false;
        }
        return true;
    }

    @Inject(method = "getPathTypeWithinMobBB", at = @At(value = "INVOKE",
        target = "Lnet/minecraft/world/level/pathfinder/WalkNodeEvaluator;getPathType(Lnet/minecraft/world/level/pathfinder/PathfindingContext;III)Lnet/minecraft/world/level/pathfinder/PathType;",
        ordinal = 1))
    private void techperf$railDependsOnMobPos(PathfindingContext ctx, int x, int y, int z, CallbackInfoReturnable<java.util.Set<PathType>> cir) {
        this.techperf$sawRail = true;
    }

    /**
     * @author techperf
     * @reason Jump height reads an attribute map on every neighbour; it cannot change during one synchronous search.
     */
    @Overwrite
    private double getMobJumpHeight() {
        double j = this.techperf$jump;
        if (Double.isNaN(j)) {
            j = Math.max(1.125, (double) this.mob.maxUpStep());
            if (this.currentContext != null) this.techperf$jump = j;
        } else if (Verify.ON) {
            Verify.check("path.jumpHeight", Math.max(1.125, (double) this.mob.maxUpStep()) == j, this.mob);
        }
        return j;
    }

    @Inject(method = "done", at = @At("HEAD"))
    private void techperf$done(CallbackInfo ci) {
        this.techperf$jump = Double.NaN;
        this.techperf$floor.clear();
        this.techperf$types.clear();
    }

    /**
     * @author techperf
     * @reason Per-search memo of vanilla's own computation (allocation-free).
     */
    @Overwrite
    protected double getFloorLevel(BlockPos pos) {
        if (this.currentContext == null) return this.techperf$floorVanilla(pos);
        long key = pos.asLong();
        int i = this.techperf$floor.find(key);
        if (i >= 0) {
            double v = this.techperf$floor.valueAt(i);
            if (Verify.ON) {
                double real = this.techperf$floorVanilla(pos);
                Verify.check("path.floorLevel", Double.compare(real, v) == 0, pos + " cached=" + v + " real=" + real);
            }
            return v;
        }
        double v = this.techperf$floorVanilla(pos);
        this.techperf$floor.put(key, v);
        return v;
    }

    /** Vanilla body of WalkNodeEvaluator.getFloorLevel(BlockPos). */
    @Unique
    private double techperf$floorVanilla(BlockPos pos) {
        net.minecraft.world.level.BlockGetter level = this.currentContext.level();
        return (this.canFloat() || this.isAmphibious()) && level.getFluidState(pos).is(net.minecraft.tags.FluidTags.WATER)
            ? pos.getY() + 0.5 : WalkNodeEvaluator.getFloorLevel(level, pos);
    }

    @Shadow protected abstract boolean isAmphibious();


    /**
     * @author techperf
     * @reason Same result as vanilla's computeIfAbsent on a per-search map, without boxing/lambda allocation.
     */
    @Overwrite
    protected PathType getCachedPathType(int x, int y, int z) {
        long key = BlockPos.asLong(x, y, z);
        PathType t = this.techperf$types.get(key);
        if (t == null) {
            SharedPathTypeCache sh = this.techperf$shared;
            if (sh != null && this.techperf$footprintInRegion(x, z)) {
                t = sh.get(x, y, z, this.techperf$profile, this.techperf$search);
                if (t != null) {
                    if (Verify.ON) {
                        PathType real = this.getPathTypeOfMob(this.currentContext, x, y, z, this.mob);
                        Verify.check("path.sharedType", real == t, x + "," + y + "," + z + " shared=" + t + " real=" + real + " mob=" + this.mob);
                    }
                } else {
                    this.techperf$sawRail = false;
                    t = this.getPathTypeOfMob(this.currentContext, x, y, z, this.mob);
                    if (!this.techperf$sawRail) sh.put(x, y, z, this.techperf$profile, this.techperf$search, t);
                }
            } else {
                t = this.getPathTypeOfMob(this.currentContext, x, y, z, this.mob);
            }
            this.techperf$types.put(key, t);
        } else if (Verify.ON) {
            PathType real = this.getPathTypeOfMob(this.currentContext, x, y, z, this.mob);
            Verify.check("path.cachedType", real == t, x + "," + y + "," + z + " cached=" + t + " real=" + real);
        }
        return t;
    }
}
