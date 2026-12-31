// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import dev.techperf.util.Verify;
import java.util.IdentityHashMap;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LightBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Entity.collide(movement) only reads the entity's box, the movement, onGround, maxUpStep and its Y, the blocks around
 * it, other entities it can collide with, and the world border. A mob that keeps walking into the same wall (a villager
 * in its cell, a mob in a storage pod) asks the same question every tick. When the same question comes twice in a row
 * and the area is made of blocks whose collision shape depends only on the block state, the answer is remembered and
 * reused while:
 * <ul>
 *   <li>the box, movement, onGround, maxUpStep and Y are exactly the same;</li>
 *   <li>no block changed its collision shape in the 4x4x4 cells around it (each section counts those changes per cell)
 *       and the same chunks are loaded;</li>
 *   <li>no collidable entity (boat, shulker, ...) is in the way, and the world border is far away.</li>
 * </ul>
 * Anything else, and the full calculation runs as usual.
 */
public final class CollideCache {
    public CollideCache() {}
    /** A store that fails (a block with a dynamic shape nearby: bamboo, moving piston, ...) backs off like an unused one. */
    public static final boolean NC_FAIL_BACKOFF = !Boolean.getBoolean("techperf.noNcFailBackoff");
    public static long ncFails;
    public static final boolean OWN_CHUNK = !Boolean.getBoolean("techperf.noOwnChunkSkip");
    /** Cache for Level.findSupportingBlock: blocks only (no entities, no border are read there). */
    private boolean blocksOnly;
    public static CollideCache forSupport() { CollideCache c = new CollideCache(); c.blocksOnly = true; return c; }

    public static final boolean SUPPORT = !Boolean.getBoolean("techperf.noSupportCache");
    public static long supHits, supStores;
    private java.util.Optional<net.minecraft.core.BlockPos> supResult;

    /**
     * Level.findSupportingBlock(entity, box) for a mob standing still: the answer depends on the box, the entity's
     * position (nearest block wins), and the collision shapes of the blocks in the box. It is reused while the box and
     * position are exactly the same, the same chunks are loaded, no block was set in the sections around it, and every
     * block there has a shape that depends only on its state.
     */
    public java.util.Optional<net.minecraft.core.BlockPos> support(Entity e, AABB box, java.util.function.Supplier<java.util.Optional<net.minecraft.core.BlockPos>> original) {
        Level level = e.level();
        if (!(e instanceof LivingEntity) || level.isClientSide()) return original.get();
        Vec3 p = e.position();
        boolean same = hasKey && level == this.level && box.minX == x0 && box.minY == y0 && box.minZ == z0
                && box.maxX == x1 && box.maxY == y1 && box.maxZ == z1 && p.x == mx && p.y == my && p.z == mz;
        if (same && valid) {
            if (stillValid(e, level, box, Vec3.ZERO)) {
                supHits++;
                if (Verify.ON) {
                    java.util.Optional<net.minecraft.core.BlockPos> real = original.get();
                    Verify.check("collide.support", real.equals(supResult), e + " " + real + " vs " + supResult);
                    return real;
                }
                return supResult;
            }
            valid = false;
            backoff = Math.min(backoff * 2 + 1, 64);
            cooldown = backoff;
        }
        java.util.Optional<net.minecraft.core.BlockPos> r = original.get();
        if (!same) {
            hasKey = true; this.level = level;
            x0 = box.minX; y0 = box.minY; z0 = box.minZ; x1 = box.maxX; y1 = box.maxY; z1 = box.maxZ;
            mx = p.x; my = p.y; mz = p.z; step = 0;
            valid = false; cooldown = 0; backoff = 0;
        } else if (cooldown > 0) {
            cooldown--;
        } else if (store(e, level, box, Vec3.ZERO, false)) {
            supResult = r; valid = true; supStores++;
        } else {
            backoff = Math.min(backoff * 2 + 1, 64);
            cooldown = backoff;
        }
        return r;
    }

    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noCollideCache");
    /** Dropped items use the same caches (movement and the "am I stuck in a block" check). */
    public static final boolean ITEMS = !Boolean.getBoolean("techperf.noItemCollideCache");
    public static long ncHits, ncStores;
    /** noCollision only: same-box ticks in a row, ticks to wait before storing, hits since the last store. */
    private int ncStreak, ncBackoff, ncUsed;

    // key of the last call
    private boolean hasKey;
    private double x0, y0, z0, x1, y1, z1, mx, my, mz, posY;
    private boolean onGround, descending;
    private float step;
    private boolean stepKnown;
    /** Scaffolding may be cached for collide(): its shape reads only isPlacement, the entity's Y and isDescending, all in the key. */
    private boolean allowScaffold;
    public static final boolean SCAFFOLD = !Boolean.getBoolean("techperf.noCollideScaffold");
    // remembered answer
    private boolean valid;
    private Vec3 result;
    private AABB region;
    private Level level;
    private LevelChunk[] chunks = new LevelChunk[4];
    private int[] chunkXZ = new int[8];
    private int nChunks;
    private LevelChunkSection[] sections = new LevelChunkSection[16];
    private int[] versions = new int[16];
    private final int[] cellRange = new int[16];
    private int nSections;
    private int cooldown, backoff;

    public static long hits, stores, misses;

    public interface Holder { CollideCache techperf$collideCache(); }

    public interface Collide { Vec3 call(Vec3 movement); }

    public Vec3 collide(Entity e, Vec3 move, Collide original) {
        Level level = e.level();
        if (!(e instanceof LivingEntity || (ITEMS && e instanceof net.minecraft.world.entity.item.ItemEntity)) || level.isClientSide()) return original.call(move);
        AABB box = e.getBoundingBox();
        boolean og = e.onGround();
        double py = e.getY();
        boolean desc = e.isDescending();
        boolean same0 = hasKey && level == this.level && desc == descending && box.minX == x0 && box.minY == y0 && box.minZ == z0
                && box.maxX == x1 && box.maxY == y1 && box.maxZ == z1 && move.x == mx && move.y == my && move.z == mz
                && og == onGround && py == posY;
        // maxUpStep is an attribute lookup: only ask for it when everything else already matches (a moving mob never does).
        float st = same0 ? e.maxUpStep() : Float.NaN;
        boolean same = same0 && stepKnown && st == step;
        if (same && valid) {
            if (stillValid(e, level, box, move)) {
                hits++;
                if (Verify.ON) {
                    Vec3 real = original.call(move);
                    Verify.check("collide.cache", real.equals(result), e + " " + move + " " + real + " vs " + result);
                    return real;
                }
                return result;
            }
            valid = false;
            backoff = Math.min(backoff * 2 + 1, 64);
            cooldown = backoff;
        }
        Vec3 r = original.call(move);
        if (!same) {
            hasKey = true; this.level = level;
            x0 = box.minX; y0 = box.minY; z0 = box.minZ; x1 = box.maxX; y1 = box.maxY; z1 = box.maxZ;
            mx = move.x; my = move.y; mz = move.z; onGround = og; step = st; stepKnown = same0; posY = py; descending = desc;
            valid = false; cooldown = 0; backoff = 0; misses++;
        } else if (cooldown > 0) {
            cooldown--;
        } else if (store(e, level, box, move, SCAFFOLD)) {
            result = r; valid = true; stores++;
        } else {
            backoff = Math.min(backoff * 2 + 1, 64);
            cooldown = backoff;
        }
        return r;
    }

    /**
     * ItemEntity's every-tick "am I inside a block?" check: level.noCollision(item, box). A resting item asks the same
     * question every tick. A "no collision" answer is reused while the box is exactly the same, no block was set in the
     * sections around it, the same chunks are loaded, every block there has a fixed shape, no collidable entity (boat,
     * shulker, ...) touches it and the world border is far away. Otherwise the full check runs.
     */
    public boolean noCollision(Entity e, AABB box, java.util.function.BooleanSupplier original) {
        Level level = e.level();
        boolean same = hasKey && level == this.level && box.minX == x0 && box.minY == y0 && box.minZ == z0
                && box.maxX == x1 && box.maxY == y1 && box.maxZ == z1 && !allowScaffold;
        if (same && valid) {
            if (stillValid(e, level, box, Vec3.ZERO)) {
                ncHits++; ncUsed++;
                if (Verify.ON) {
                    boolean real = original.getAsBoolean();
                    Verify.check("item.noCollision", real, e + " " + box);
                    return real;
                }
                return true;
            }
            valid = false;
        }
        boolean r = original.getAsBoolean();
        if (!same) {
            // A stored answer that was never used: the item only paused. Wait longer before the next store.
            if (valid && ncUsed == 0) ncBackoff = Math.min(ncBackoff * 2 + 1, 32);
            else if (ncUsed > 0) ncBackoff = 0;
            hasKey = true; this.level = level;
            x0 = box.minX; y0 = box.minY; z0 = box.minZ; x1 = box.maxX; y1 = box.maxY; z1 = box.maxZ;
            valid = false; ncStreak = 0; ncUsed = 0;
        } else if (r && ++ncStreak > ncBackoff) {
            step = 0;
            if (store(e, level, box, Vec3.ZERO, false)) { valid = true; ncStores++; ncUsed = 0; }
            else if (NC_FAIL_BACKOFF) { ncBackoff = Math.min(ncBackoff * 2 + 1, 32); ncStreak = 0; ncFails++; }
        }
        return r;
    }

    /** The remembered answer for exactly this question is "can't move at all" and still holds (step height: see RestMemo). */
    public boolean stillBlocked(Entity e, double fallSpeed) {
        Level level = e.level();
        AABB box = e.getBoundingBox();
        return valid && hasKey && level == this.level && box.minX == x0 && box.minY == y0 && box.minZ == z0
                && box.maxX == x1 && box.maxY == y1 && box.maxZ == z1 && mx == 0.0 && my == fallSpeed && mz == 0.0
                && onGround && e.onGround() && e.getY() == posY && e.isDescending() == descending
                && result.x == 0.0 && result.y == 0.0 && result.z == 0.0
                && stillValid(e, level, box, new Vec3(0.0, fallSpeed, 0.0));
    }

    private static AABB region(Entity e, AABB box, Vec3 move, float step) {
        // Covers the movement box and the step-up box (box grown towards the movement and up by maxUpStep, down by 1e-5);
        // block lookups go one block further for shapes taller than a block.
        AABB a = box.expandTowards(move).expandTowards(0.0, step, 0.0).expandTowards(0.0, -1.0E-5, 0.0);
        return a.inflate(1.0E-7);
    }

    private boolean noEntitiesNoBorder(Entity e, Level level, AABB box, Vec3 move, AABB region) {
        if (blocksOnly) return true;
        WorldBorder b = level.getWorldBorder();
        if (b.isInsideCloseToBorder(e, region)) return false;
        AABB far = region.inflate(2.0);
        if (!b.isWithinBounds(far)) return false;
        AABB q = box.expandTowards(move);
        if (level instanceof net.minecraft.server.level.ServerLevel sl && HardNone.noneNear(sl, q)) {
            if (Verify.ON) Verify.check("collide.hardNone", level.getEntityCollisions(e, q).isEmpty(), e + " " + q);
            return true;
        }
        return level.getEntityCollisions(e, q).isEmpty();
    }

    /** Count block changes per 4x4x4 cell and only when the collision shape changed. Off: every change in the section counts. */
    public static final boolean CELLS = !Boolean.getBoolean("techperf.noCollideCells");

    /** The cells of section (cx, sy, cz) that the block range touches: first and last per axis, two bits each. */
    private static int cellRange(int bx0, int by0, int bz0, int bx1, int by1, int bz1, int cx, int sy, int cz) {
        return cells(bx0, bx1, cx) | cells(by0, by1, sy) << 4 | cells(bz0, bz1, cz) << 8;
    }
    private static int cells(int b0, int b1, int section) {
        int base = section << 4;
        return Math.max(b0 - base, 0) >> 2 | Math.min(b1 - base, 15) >> 2 << 2;
    }

    /** The change count that the remembered answer depends on in section i. Counts only grow, so any change moves the sum. */
    private int version(int i) {
        SectionVersion s = (SectionVersion) sections[i];
        if (!CELLS) return s.techperf$version();
        int[] c = s.techperf$shapeCells(true);
        int r = cellRange[i], sum = 0;
        for (int y = r >> 4 & 3; y <= (r >> 6 & 3); y++)
            for (int z = r >> 8 & 3; z <= (r >> 10 & 3); z++)
                for (int x = r & 3; x <= (r >> 2 & 3); x++) sum += c[x | z << 2 | y << 4];
        return sum;
    }

    /**
     * Two states that every remembered collision answer treats alike: both have a shape that depends only on the state,
     * and it is the same shape (redstone switching, crops growing, air to torch). Anything unusual counts as a change.
     */
    public static boolean sameCollisions(BlockState a, BlockState b) {
        if (a == b) return true;
        return staticShape(a, true, false) && staticShape(b, true, false)
                && a.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO)
                == b.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO);
    }

    private boolean stillValid(Entity e, Level level, AABB box, Vec3 move) {
        // The ticking entity's own chunk is entity-ticking, so it is loaded at FULL; the stored chunk object is still the
        // one at that position as long as it was not unloaded. Other chunks are looked up.
        int ocx = net.minecraft.core.SectionPos.blockToSectionCoord(e.getBlockX()), ocz = net.minecraft.core.SectionPos.blockToSectionCoord(e.getBlockZ());
        for (int i = 0; i < nChunks; i++) {
            if (OWN_CHUNK && chunkXZ[2 * i] == ocx && chunkXZ[2 * i + 1] == ocz && !level.isClientSide()
                    && ((dev.techperf.mixin.collide.LevelChunkLoadedAccess) chunks[i]).techperf$loaded()) {
                if (Verify.ON) Verify.check("collide.ownChunk", level.getChunkForCollisions(ocx, ocz) == chunks[i], e);
                continue;
            }
            if (level.getChunkForCollisions(chunkXZ[2 * i], chunkXZ[2 * i + 1]) != chunks[i]) return false;
        }
        for (int i = 0; i < nSections; i++)
            if (version(i) != versions[i]) return false;
        return noEntitiesNoBorder(e, level, box, move, region);
    }

    private boolean store(Entity e, Level level, AABB box, Vec3 move, boolean scaffoldOk) {
        allowScaffold = false;
        AABB reg = region(e, box, move, step);
        if (!noEntitiesNoBorder(e, level, box, move, reg)) return false;
        int bx0 = Mth.floor(reg.minX) - 1, bx1 = Mth.floor(reg.maxX) + 1;
        int by0 = Mth.floor(reg.minY) - 1, by1 = Mth.floor(reg.maxY) + 1;
        int bz0 = Mth.floor(reg.minZ) - 1, bz1 = Mth.floor(reg.maxZ) + 1;
        int cx0 = bx0 >> 4, cx1 = bx1 >> 4, cz0 = bz0 >> 4, cz1 = bz1 >> 4;
        int nc = (cx1 - cx0 + 1) * (cz1 - cz0 + 1);
        if (nc > 4) return false;
        int sy0 = Math.max(by0 >> 4, level.getMinSectionY()), sy1 = Math.min(by1 >> 4, level.getMaxSectionY());
        int ns = nc * Math.max(0, sy1 - sy0 + 1);
        if (ns > 16) return false;
        boolean standsOnFluid = standsOnFluid(e);
        nChunks = 0; nSections = 0;
        for (int cx = cx0; cx <= cx1; cx++) for (int cz = cz0; cz <= cz1; cz++) {
            if (!(level.getChunkForCollisions(cx, cz) instanceof LevelChunk chunk)) { nChunks = nSections = 0; return false; }
            chunks[nChunks] = chunk; chunkXZ[2 * nChunks] = cx; chunkXZ[2 * nChunks + 1] = cz; nChunks++;
            for (int sy = sy0; sy <= sy1; sy++) {
                LevelChunkSection s = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                sections[nSections] = s; cellRange[nSections] = cellRange(bx0, by0, bz0, bx1, by1, bz1, cx, sy, cz); versions[nSections] = version(nSections); nSections++;
                if (s.hasOnlyAir()) continue;
                int xa = Math.max(bx0, cx << 4), xb = Math.min(bx1, (cx << 4) + 15);
                int ya = Math.max(by0, sy << 4), yb = Math.min(by1, (sy << 4) + 15);
                int za = Math.max(bz0, cz << 4), zb = Math.min(bz1, (cz << 4) + 15);
                for (int y = ya; y <= yb; y++) for (int z = za; z <= zb; z++) for (int x = xa; x <= xb; x++)
                {
                    BlockState bs = s.getBlockState(x & 15, y & 15, z & 15);
                    if (!staticShape(bs, standsOnFluid, scaffoldOk)) { nChunks = nSections = 0; return false; }
                    if (scaffoldOk && bs.getBlock() instanceof ScaffoldingBlock) allowScaffold = true;
                }
            }
        }
        region = reg;
        return true;
    }

    /** Per Block: 0 unknown, 1 shape depends only on the state, 2 dynamic. A racy first write stores the same value. */
    public interface StaticFlag { byte techperf$staticFlag(); void techperf$setStaticFlag(byte v); }
    private static final Map<Class<?>, Boolean> FLUID_STANDERS = new java.util.concurrent.ConcurrentHashMap<>();

    /** The block's collision shape depends only on its state (not on the entity, a block entity or anything else). */
    public static boolean staticShape(BlockState s, boolean standsOnFluid, boolean scaffoldOk) {
        Block b = s.getBlock();
        if (scaffoldOk && b.getClass() == ScaffoldingBlock.class) return true;
        if (b instanceof LiquidBlock) return !standsOnFluid;
        StaticFlag f = (StaticFlag) b;
        byte v = f.techperf$staticFlag();
        if (v == 0) {
            boolean st = !b.hasDynamicShape()
                && !(b instanceof ScaffoldingBlock) && !(b instanceof PowderSnowBlock) && !(b instanceof LightBlock)
                && !dev.techperf.compat.ModCompat.shapeChanged(b.getClass())
                && "minecraft".equals(BuiltInRegistries.BLOCK.getKey(b).getNamespace());
            v = st ? (byte) 1 : (byte) 2;
            f.techperf$setStaticFlag(v);
        }
        return v == 1;
    }

    /** Runtime name of LivingEntity.canStandOnFluid(FluidState): "method_26319" on a real server, so a plain
     *  "canStandOnFluid" lookup failed there and every mob was treated as a fluid stander (water never cached). */
    private static final String CAN_STAND_ON_FLUID = "canStandOnFluid";

    /** Liquids are solid only to entities that can stand on them (striders): LivingEntity.canStandOnFluid overridden. */
    public static boolean standsOnFluid(Entity e) {
        if (!(e instanceof LivingEntity)) return false;
        return FLUID_STANDERS.computeIfAbsent(e.getClass(), c -> {
            try { return c.getMethod(CAN_STAND_ON_FLUID, FluidState.class).getDeclaringClass() != LivingEntity.class; }
            catch (Throwable t) { return true; }
        });
    }
}
