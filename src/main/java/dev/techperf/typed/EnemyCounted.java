// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.typed;

/** Per entity section: number of Enemy entities (hostile mobs) and of guardian prey (players, squids, axolotls). */
public interface EnemyCounted {
    int techperf$enemies();
    int techperf$guardianPrey();
    /** Entities whose class overrides Entity.canBeCollidedWith (boats, shulkers, minecarts, ...): the only ones that can block movement. */
    int techperf$hard();

    java.util.Map<Class<?>, Boolean> HARD = new java.util.concurrent.ConcurrentHashMap<>();
    String CAN_BE_COLLIDED_WITH = "canBeCollidedWith";

    static boolean isHard(Object e) {
        return HARD.computeIfAbsent(e.getClass(), c -> {
            try { return c.getMethod(CAN_BE_COLLIDED_WITH, net.minecraft.world.entity.Entity.class).getDeclaringClass() != net.minecraft.world.entity.Entity.class; }
            catch (Throwable t) { return true; }
        });
    }

    static boolean isGuardianPrey(Object e) {
        return e instanceof net.minecraft.world.entity.player.Player || e instanceof net.minecraft.world.entity.animal.squid.Squid
                || e instanceof net.minecraft.world.entity.animal.axolotl.Axolotl;
    }
}
