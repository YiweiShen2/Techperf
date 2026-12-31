// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.world;

import dev.techperf.pathing.LevelPathCacheHolder;
import dev.techperf.pathing.SharedPathTypeCache;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public class ServerLevelMixin implements LevelPathCacheHolder, dev.techperf.shulker.BlockFreeCache.Holder {
    @Unique private final dev.techperf.shulker.BlockFreeCache techperf$bfc = new dev.techperf.shulker.BlockFreeCache();
    @Override public dev.techperf.shulker.BlockFreeCache techperf$blockFreeCache() { return this.techperf$bfc; }
    @Unique private final SharedPathTypeCache techperf$cache = new SharedPathTypeCache();

    @Override
    public SharedPathTypeCache techperf$pathCache() { return this.techperf$cache; }
}
