// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import java.util.List;
import net.caffeinemc.mods.lithium.common.entity.LithiumEntityCollisions;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Calls into Lithium. Kept out of the mixin classes: Mixin resolves every class a mixin method references while
 * applying it, so a direct reference there fails to load when Lithium is not installed. Only call these when
 * Lithium is loaded.
 */
public final class LithiumBridge {
    private LithiumBridge() {}

    public static List<VoxelShape> blockCollisions(Level level, Entity entity, AABB box) {
        return LithiumEntityCollisions.getBlockCollisions(level, entity, box);
    }

    public static boolean noHardEntityOrBorderCollision(Level level, Entity entity, AABB box) {
        return !LithiumEntityCollisions.doesBoxCollideWithHardEntities(level, entity, box)
                && !LithiumEntityCollisions.doesBoxCollideWithWorldBorder(level, entity, box);
    }

    public static boolean noHardEntity(Level level, Entity entity, AABB box) {
        return !LithiumEntityCollisions.doesBoxCollideWithHardEntities(level, entity, box);
    }

    public static boolean noBorderCollision(Level level, Entity entity, AABB box) {
        return !LithiumEntityCollisions.doesBoxCollideWithWorldBorder(level, entity, box);
    }

    public static boolean noBlockCollision(Level level, Entity entity, AABB box) {
        return !LithiumEntityCollisions.doesBoxCollideWithBlocks(level, entity, box);
    }
}
