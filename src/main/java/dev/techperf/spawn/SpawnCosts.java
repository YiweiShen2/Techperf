// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.spawn;

import dev.techperf.mixin.spawn.AttributeSamplerAccessor;
import dev.techperf.mixin.spawn.AttributeSystemAccessor;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.attribute.EnvironmentAttributeSystem;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.biome.MobSpawnSettings;

/**
 * Counting mobs for natural spawning reads the biome under every mob, only to ask whether that biome gives the mob's
 * type a spawn cost (endermen in warped forests, ghasts in soul sand valleys, ...). For a type that no biome in the
 * game gives a cost, the answer is always "none", so the biome is not read. That holds only while the spawn list comes
 * from the biome and nothing else; if a data pack or mod adds another source, every mob is looked up as in vanilla.
 */
public final class SpawnCosts {
    private SpawnCosts() {}
    public static final boolean ON = !Boolean.getBoolean("techperf.noSpawnCostSkip");

    /** True if a mob of this type has no spawn cost anywhere in this level. */
    public static boolean never(ServerLevel level, EntityType<?> type) {
        SpawnMemo m = ((SpawnMemo.Holder) level).techperf$spawnMemo();
        EnvironmentAttributeSystem system = level.environmentAttributes();
        if (m.costlyOf != system) { m.costly = costly(level, system); m.costlyOf = system; }
        return m.costly != null && !m.costly.contains(type);
    }

    private static Set<EntityType<?>> costly(ServerLevel level, EnvironmentAttributeSystem system) {
        Object sampler = ((AttributeSystemAccessor) system).techperf$samplers().get(EnvironmentAttributes.NATURAL_MOB_SPAWNS);
        if (sampler == null) return null;
        List<?> layers = ((AttributeSamplerAccessor) sampler).techperf$allLayers();
        if (layers.size() != 1 || !layers.getFirst().getClass().getName().equals("net.minecraft.world.attribute.EnvironmentAttributeSystem$BiomeLayer")) return null;
        MobSpawnSettings base = (MobSpawnSettings) ((AttributeSamplerAccessor) sampler).techperf$baseValue();
        Set<EntityType<?>> out = new HashSet<>(base.allSpawnCosts().keySet());
        level.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(b ->
                out.addAll(b.value().getAttributes().applyModifier(EnvironmentAttributes.NATURAL_MOB_SPAWNS, base).allSpawnCosts().keySet()));
        return out;
    }
}
