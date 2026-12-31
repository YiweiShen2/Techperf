// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.rest;

import dev.techperf.collide.CollideCache;
import java.util.Optional;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * A mob or armor stand that stands still still does its whole movement step every tick: gravity pulls it down, the
 * floor stops it, and it ends exactly where and how it started. Once that has happened, the next step has the same
 * outcome as long as everything it reads is the same. This remembers what was read; see RestingMobMixin for the use.
 */
public final class RestMemo {
    public static final boolean ON = !Boolean.getBoolean("techperf.noRestSkip") && CollideCache.ENABLED && CollideCache.CELLS;
    public static long skipped, recorded;

    /** Goes up whenever an attribute of the entity changes (gravity, friction, step height, ...). */
    public interface AttributeVersion { int techperf$attributeVersion(); }

    public boolean valid;
    public Level level;
    public Vec3 position;
    public double fallSpeed;
    public Vec3 after;
    public Optional<BlockPos> support;
    public int attributes, tagEpoch;
    public BlockState feet;
    /** The other blocks the step reads: under the feet, what it stands on, what slows or speeds it. */
    public final BlockPos[] at = new BlockPos[5];
    public final BlockState[] was = new BlockState[5];
    public int count;

    public void block(Level level, BlockPos pos) {
        for (int i = 0; i < count; i++) if (at[i].equals(pos)) return;
        at[count] = pos.immutable();
        was[count++] = level.getBlockState(pos);
    }

    public boolean sameBlocks(Level level) {
        for (int i = 0; i < count; i++) if (level.getBlockState(at[i]) != was[i]) return false;
        return true;
    }

    /** Anything here that a mob class changes for itself (a climbing spider, a shulker) makes that class run the normal step. */
    private static final Set<String> READ = Set.of("move", "collide", "getGravity", "getDefaultGravity", "getEffectiveGravity",
            "onClimbable", "maybeBackOffFromEdge", "maxUpStep", "getBlockSpeedFactor", "getOnPos", "getOnPosLegacy",
            "getBlockPosBelowThatAffectsMyMovement", "setOnGroundWithMovement", "checkSupportingBlock", "setOnGround", "onGround",
            "isSuppressingBounce", "getEntityBounciness", "omnidirectionalAirMover", "shouldDiscardFriction", "moveRelative",
            "setDeltaMovement", "getDeltaMovement", "addDeltaMovement", "canSimulateMovement", "isLocalInstanceAuthoritative",
            "isNoGravity", "getAttributeValue", "isStateClimbable", "recordMovement", "getMoveSimulationType", "isDescending",
            "getInBlockState", "isHorizontalCollisionMinor", "hasEffect", "getEffect", "getAttributes", "blockPosition", "position",
            "getBoundingBox", "getFlyingSpeed", "travelInAir", "handleOnClimbable", "handleRelativeFrictionAndCalculateMovement",
            "isPassenger", "isSpectator", "applyMovementEmissionAndPlaySound");

    private static final ClassValue<Boolean> PLAIN = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> type) {
            if (!type.getName().startsWith("net.minecraft.") || Player.class.isAssignableFrom(type)) return false;
            try {
                for (Class<?> c = type; c != LivingEntity.class; c = c.getSuperclass())
                    for (java.lang.reflect.Method m : c.getDeclaredMethods()) if (READ.contains(m.getName())) return false;
                return true;
            } catch (Throwable t) { return false; }
        }
    };

    public static boolean plain(LivingEntity e) { return PLAIN.get(e.getClass()); }
}
