// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.shulker;

import dev.techperf.push.HardScan;
import dev.techperf.push.SectionScan;
import dev.techperf.compat.LithiumBridge;
import dev.techperf.util.Verify;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;

/** The part of Level.noCollision that comes after the blocks: solid entities, then the world border. No side effects. */
public final class ShulkerSpace {
    private static final boolean HARD_SCAN = !Boolean.getBoolean("techperf.noShulkerHardScan");
    private static final boolean LITHIUM = FabricLoader.getInstance().isModLoaded("lithium");

    private ShulkerSpace() {}

    public static boolean noEntityOrBorder(ServerLevel level, Entity entity, AABB box) {
        if (HARD_SCAN && SectionScan.usable(level)) {
            // Lithium counts a box of size <= 1e-7 as empty, vanilla only < 1e-7.
            double size = box.getSize();
            boolean empty = LITHIUM ? size <= 1.0E-7 : size < 1.0E-7;
            boolean fast = !empty && HardScan.anyCollidable(level, entity, box);
            if (Verify.ON) {
                boolean ref = LITHIUM ? !LithiumBridge.noHardEntity(level, entity, box) : !level.noEntityCollision(entity, box);
                Verify.check("shulker.hardScan", ref == fast, entity + " box=" + box);
            }
            if (fast) return false;
            return LITHIUM ? LithiumBridge.noBorderCollision(level, entity, box) : level.noBorderCollision(entity, box);
        }
        // Exactly the tail of Lithium's Level.noCollision, which is what this call runs when Lithium is installed.
        if (LITHIUM) return LithiumBridge.noHardEntityOrBorderCollision(level, entity, box);
        return level.noEntityCollision(entity, box) && level.noBorderCollision(entity, box);
    }
}
