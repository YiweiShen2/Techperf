// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.push;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.vehicle.minecart.AbstractMinecart;

/**
 * Minecarts stacked on one spot. Every tick each cart asks for all entities around it and pushes the other carts, so n
 * carts cost n x n. AbstractMinecart.push does nothing when the two are less than 0.01 blocks apart sideways, and a
 * vanilla cart's isPushable is always true and changes nothing, so carts at the same spot can be left out of the list.
 * Pushing changes speeds, not positions, so the distances hold while the list is worked through.
 */
public final class CartStack {
    private CartStack() {}
    public static final boolean ON = !Boolean.getBoolean("techperf.noCartStack") && !SectionScan.NO_VANILLA_SECTIONS;
    /** The constant AbstractMinecart.push compares the squared distance with. */
    static final double MIN_DIST = 1.0E-4F;

    private static final ClassValue<Boolean> VANILLA = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) { return c.getName().startsWith("net.minecraft."); }
    };

    static boolean isCart(Entity e) { return e instanceof AbstractMinecart && VANILLA.get(e.getClass()); }

    /** Whether e.push(a cart at x, z) does nothing because both stand at the same spot. */
    public static boolean noPush(Entity e, double x, double z) {
        if (!isCart(e)) return false;
        double dx = x - e.getX(), dz = z - e.getZ();
        return !(dx * dx + dz * dz >= MIN_DIST);
    }
}
