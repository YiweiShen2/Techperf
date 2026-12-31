// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.spawn.SpawnMemo;
import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Two exact shortcuts in natural spawning (see SpawnMemo):
 * - getRandomSpawnMobAt reads the biome at the spot only to test the reduced-fish tag, which only matters for
 *   WATER_AMBIENT. For every other category the value is never looked at, so it is not read.
 * - The mob list found while picking the mob is reused when the same spot, category and dimension is confirmed
 *   straight after, instead of being looked up a second time.
 * Neither changes random number use: the biome read and the list lookups draw no random numbers.
 */
@Mixin(NaturalSpawner.class)
public abstract class NaturalSpawnerMemoMixin {
    private static final String MOBS_AT = "Lnet/minecraft/world/level/NaturalSpawner;mobsAt(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/chunk/ChunkGenerator;Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/core/BlockPos;)Lnet/minecraft/util/random/WeightedList;";

    @Inject(method = "spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at = @At("HEAD"))
    private static void techperf$resetMemo(MobCategory category, ServerLevel level, ChunkAccess chunk, BlockPos start,
                                           NaturalSpawner.SpawnPredicate test, NaturalSpawner.AfterSpawnCallback cb, CallbackInfo ci) {
        ((SpawnMemo.Holder) level).techperf$spawnMemo().set = false;
    }

    @WrapOperation(method = "getRandomSpawnMobAt", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;getBiome(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Holder;"))
    private static Holder<Biome> techperf$biomeOnlyForFish(ServerLevel level, BlockPos pos, Operation<Holder<Biome>> original,
                                                          @Local(argsOnly = true) MobCategory category) {
        if (SpawnMemo.BIOME_SKIP && category != MobCategory.WATER_AMBIENT && !Verify.ON) return null;
        return original.call(level, pos);
    }

    @WrapOperation(method = "getRandomSpawnMobAt", at = @At(value = "INVOKE", target = MOBS_AT))
    private static WeightedList<MobSpawnSettings.SpawnerData> techperf$remember(ServerLevel level, StructureManager sm, ChunkGenerator gen,
                                                                               MobCategory category, BlockPos pos,
                                                                               Operation<WeightedList<MobSpawnSettings.SpawnerData>> original) {
        WeightedList<MobSpawnSettings.SpawnerData> list = original.call(level, sm, gen, category, pos);
        SpawnMemo m = ((SpawnMemo.Holder) level).techperf$spawnMemo();
        if (SpawnMemo.ON) { m.set = true; m.category = category; m.pos = pos.asLong(); m.list = list; }
        return list;
    }

    @WrapOperation(method = "canSpawnMobAt", at = @At(value = "INVOKE", target = MOBS_AT))
    private static WeightedList<MobSpawnSettings.SpawnerData> techperf$reuse(ServerLevel level, StructureManager sm, ChunkGenerator gen,
                                                                            MobCategory category, BlockPos pos,
                                                                            Operation<WeightedList<MobSpawnSettings.SpawnerData>> original) {
        SpawnMemo m = ((SpawnMemo.Holder) level).techperf$spawnMemo();
        boolean hit = m.set && m.category == category && m.pos == pos.asLong();
        m.set = false;
        if (!hit) { m.misses++; return original.call(level, sm, gen, category, pos); }
        m.hits++;
        WeightedList<MobSpawnSettings.SpawnerData> list = m.list;
        m.list = null;
        if (Verify.ON) {
            WeightedList<MobSpawnSettings.SpawnerData> real = original.call(level, sm, gen, category, pos);
            Verify.check("spawn.mobListMemo", real == list || real.unwrap().equals(list.unwrap()), pos);
        }
        return list;
    }
}
