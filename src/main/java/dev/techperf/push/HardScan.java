// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import dev.techperf.mixin.push.EntityManagerAccessor;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import java.util.ArrayList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;

/**
 * "Is any entity that {@code self} collides with inside this box?" for a yes/no question (Level.noCollision), with
 * crowded sections looked up through their SectionIndex and the scan stopped at the first hit. Lithium and vanilla
 * build the whole list first, which is quadratic in a shulker stack. The tests are the same side-effect-free ones
 * (bounding box intersects the box grown by 1e-7, not a spectator, not self, self.canCollideWith(other)), so the
 * answer is the same; only the order they are asked in differs.
 */
public final class HardScan {
    private HardScan() {}
    private static final ThreadLocal<ArrayList<Entity>> TMP = ThreadLocal.withInitial(ArrayList::new);
    public static long calls;

    /** Caller has checked the box is not empty (lithium: size > 1e-7, vanilla: size >= 1e-7) and SectionScan.usable. */
    public static boolean anyCollidable(ServerLevel sl, Entity self, AABB box0) {
        calls++;
        AABB box = box0.inflate(1.0E-7);
        @SuppressWarnings("unchecked")
        EntitySectionStorage<Entity> storage = ((EntityManagerAccessor<Entity>) (Object) ((ServerLevelEntityAccessor) sl).techperf$entityManager()).techperf$sectionStorage();
        boolean[] found = {false};
        storage.forEachAccessibleNonEmptySection(box, section -> {
            IndexedSection is = (IndexedSection) section;
            if (is.techperf$ensureIndex(SectionScan.THRESHOLD)) {
                ArrayList<Entity> tmp = TMP.get();
                tmp.clear();
                is.techperf$sectionIndex().candidates(box, tmp);
                try {
                    for (int i = 0, n = tmp.size(); i < n; i++) {
                        if (hits(tmp.get(i), self, box)) { found[0] = true; return net.minecraft.util.Continuation.ABORT; }
                    }
                } finally { tmp.clear(); }
            } else {
                for (Object o : is.techperf$storage()) {
                    if (hits((Entity) o, self, box)) { found[0] = true; return net.minecraft.util.Continuation.ABORT; }
                }
            }
            return net.minecraft.util.Continuation.CONTINUE;
        });
        // Ender dragon parts can't be collided with (EnderDragonPart.canBeCollidedWith is Entity's false), so vanilla's
        // dragon-part tail never adds a shape here.
        return found[0];
    }

    private static boolean hits(Entity e, Entity self, AABB box) {
        return e != self && e.getBoundingBox().intersects(box) && !e.isSpectator() && self.canCollideWith(e);
    }
}
