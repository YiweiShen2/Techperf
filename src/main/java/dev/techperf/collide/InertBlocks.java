// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.collide;

import java.lang.reflect.Method;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Blocks that do nothing to an entity inside them: no fluid, and the block class keeps BlockBehaviour's empty
 * entityInside. Stone, glass, slabs... but not portals, plates, cobwebs, fire, hoppers.
 */
public final class InertBlocks {
    private InertBlocks() {}

    private static final ClassValue<Boolean> NO_EFFECT = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) { return declarer(c, "entityInside", 6) == BlockBehaviour.class; }
    };

    public static boolean inert(BlockState s) {
        return s.isAir() || s.getFluidState().isEmpty() && NO_EFFECT.get(s.getBlock().getClass());
    }

    /** The class that declares the method of this name and parameter count that {@code c} runs. */
    static Class<?> declarer(Class<?> c, String name, int params) {
        for (Class<?> k = c; k != null; k = k.getSuperclass())
            for (Method m : k.getDeclaredMethods()) if (m.getName().equals(name) && m.getParameterCount() == params && !m.isBridge()) return k;
        return null;
    }
}
