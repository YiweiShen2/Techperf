// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.typed;

import it.unimi.dsi.fastutil.objects.Object2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2LongOpenHashMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityTypeTest;

/**
 * How many entities of each class and type are stored in one level's entity sections (all of them, accessible or not).
 * A typed lookup (getEntitiesOfClass, getEntities by type) can only find entities that pass the type test, and a type
 * test only passes instances of its base class (or, for an EntityType, entities of that type). When the level holds no
 * such entity at all, the lookup finds nothing, so it is answered without walking the sections.
 * Off: -Dtechperf.noTypedLookupSkip=true.
 */
public final class EntityCounts {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noTypedLookupSkip");
    public static long skips;

    private final Reference2IntOpenHashMap<Class<?>> byClass = new Reference2IntOpenHashMap<>();
    private final Reference2IntOpenHashMap<EntityType<?>> byType = new Reference2IntOpenHashMap<>();
    /** Bumped whenever a class appears or disappears. */
    private int version = 1;
    /** base class -> version << 1 | present */
    private final Reference2LongOpenHashMap<Class<?>> presence = new Reference2LongOpenHashMap<>();

    public void add(Entity e) {
        if (byClass.addTo(e.getClass(), 1) == 0) version++;
        byType.addTo(e.getType(), 1);
    }

    public void remove(Entity e) {
        Class<?> c = e.getClass();
        int n = byClass.addTo(c, -1);
        if (n <= 1) { byClass.removeInt(c); version++; }
        EntityType<?> t = e.getType();
        if (byType.addTo(t, -1) <= 1) byType.removeInt(t);
    }

    /** False only when no stored entity can pass {@code test}. */
    public boolean mayContain(EntityTypeTest<Entity, ?> test) {
        if (test instanceof EntityType<?> t) return byType.getInt(t) > 0;
        Class<?> base = test.getBaseClass();
        if (base == Entity.class) return !byClass.isEmpty();
        long p = presence.getOrDefault(base, 0L);
        if ((int) (p >>> 1) == version) return (p & 1L) != 0;
        boolean present = false;
        for (Class<?> k : byClass.keySet()) if (base.isAssignableFrom(k)) { present = true; break; }
        presence.put(base, ((long) version << 1) | (present ? 1L : 0L));
        return present;
    }
}
