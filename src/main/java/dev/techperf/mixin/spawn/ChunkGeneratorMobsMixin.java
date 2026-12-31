// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.spawn.StructureOverrides;
import dev.techperf.util.Verify;
import it.unimi.dsi.fastutil.longs.LongSet;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * See StructureOverrides. Wraps (rather than replaces) the structure lookup in getMobsAt, so it stacks with other mods
 * that change the same call (ServerCore redirects it to avoid adding chunk tickets). The lookup itself runs exactly as
 * it would without TechPerf; afterwards, if the map it returned is the chunk's own reference map and no structure in
 * that chunk overrides spawns for this category, an empty map is returned so getMobsAt skips its structure loop.
 */
@Mixin(ChunkGenerator.class)
public abstract class ChunkGeneratorMobsMixin {
    @WrapOperation(method = "getMobsAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/StructureManager;getAllStructuresAt(Lnet/minecraft/core/BlockPos;)Ljava/util/Map;"))
    private Map<Structure, LongSet> techperf$structuresForCategory(StructureManager sm, BlockPos pos, Operation<Map<Structure, LongSet>> original,
                                                                    @Local(argsOnly = true) MobCategory category) {
        Map<Structure, LongSet> refs = original.call(sm, pos);
        if (!StructureOverrides.ENABLED) return refs;
        if (refs.isEmpty()) return refs;
        SectionPos sp = SectionPos.of(pos);
        // Already loaded by the lookup above, so this never loads or generates anything.
        ChunkAccess chunk = ((StructureManagerAccessor) sm).techperf$level().getChunk(sp.x(), sp.z(), ChunkStatus.STRUCTURE_REFERENCES, false);
        if (!(chunk instanceof StructureOverrides.Chunk c) || (c.techperf$overrideMask() >>> category.ordinal() & 1) != 0) return refs;
        // The mask describes the chunk's structures. The decision only depends on which structures the lookup returned,
        // so check they are the same set (no allocation, unlike walking the read-only view's entries).
        Map<Structure, LongSet> raw = c.techperf$rawRefs();
        if (raw.size() != refs.size()) return refs;
        for (Structure s : raw.keySet()) if (!refs.containsKey(s)) return refs;
        {
            if (Verify.ON) {
                boolean none = true;
                for (Structure s : refs.keySet()) if (s.spawnOverrides().get(category) != null) none = false;
                Verify.check("spawn.structureMask", none, pos);
            }
            return Map.of();
        }
    }
}
