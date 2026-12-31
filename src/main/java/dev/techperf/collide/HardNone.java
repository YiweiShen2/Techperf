// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import dev.techperf.push.SectionScan;
import dev.techperf.typed.EnemyCounted;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;

/**
 * level.getEntityCollisions(e, box) is empty when no entity section that the lookup can visit holds an entity whose
 * class overrides canBeCollidedWith (every other entity answers false), and there are no dragon parts.
 */
public final class HardNone {
    private HardNone() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noHardNone");

    public static boolean noneNear(ServerLevel sl, AABB box) {
        if (!ENABLED || !SectionScan.usable(sl) || !sl.dragonParts().isEmpty()) return false;
        // vanilla getEntities visits sections over the box (inflated by 1e-7) grown by 2 blocks
        int x0 = SectionPos.posToSectionCoord(box.minX - 2.0 - 1.0E-6), x1 = SectionPos.posToSectionCoord(box.maxX + 2.0 + 1.0E-6);
        int y0 = SectionPos.posToSectionCoord(box.minY - 4.0 - 1.0E-6), y1 = SectionPos.posToSectionCoord(box.maxY + 2.0 + 1.0E-6);
        int z0 = SectionPos.posToSectionCoord(box.minZ - 2.0 - 1.0E-6), z1 = SectionPos.posToSectionCoord(box.maxZ + 2.0 + 1.0E-6);
        if ((long) (x1 - x0 + 1) * (y1 - y0 + 1) * (z1 - z0 + 1) > 27) return false;
        EntitySectionStorage<Entity> st = SectionScan.storageOf(sl);
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
            EntitySection<Entity> s = st.getSection(SectionPos.asLong(x, y, z));
            if (s != null && ((EnemyCounted) (Object) s).techperf$hard() != 0) return false;
        }
        return true;
    }
}
