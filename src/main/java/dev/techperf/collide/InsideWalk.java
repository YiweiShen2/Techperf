// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.debug.DebugSubscriptions;
import net.minecraft.world.entity.Entity;

/** When the walk over the blocks an entity passed through may be skipped (see InertBlocksMixin). */
public final class InsideWalk {
    private InsideWalk() {}
    public static final boolean ON = FreeSpace.ON && !Boolean.getBoolean("techperf.noInertSkip");

    public interface Collector { boolean techperf$isEmpty(); }

    /** The walk also calls onInsideBlock on the entity, which does nothing unless its class overrides it (ender pearls). */
    private static final ClassValue<Boolean> PLAIN = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) { return InertBlocks.declarer(c, "onInsideBlock", 2) == Entity.class; }
    };

    public static boolean usable(ServerLevel level, Entity e) {
        return PLAIN.get(e.getClass()) && !level.getServer().debugSubscribers().hasAnySubscriberFor(DebugSubscriptions.ENTITY_BLOCK_INTERSECTIONS);
    }
}
