// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.util;

import java.lang.reflect.Method;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

/** Entity classes that leave "who controls this entity" to Entity's rule: its controlling passenger, if any. */
public final class PlainRiders {
    private PlainRiders() {}
    public static final boolean ON = !Boolean.getBoolean("techperf.noAuthoritySkip");
    public static final ClassValue<Boolean> PLAIN = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            if (Player.class.isAssignableFrom(c)) return false;
            for (Class<?> k = c; k != Entity.class && k != null; k = k.getSuperclass())
                for (Method m : k.getDeclaredMethods()) if (m.getName().equals("isClientAuthoritative")) return false;
            return true;
        }
    };
}
