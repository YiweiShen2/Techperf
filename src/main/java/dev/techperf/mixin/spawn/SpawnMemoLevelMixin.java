// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.spawn;

import dev.techperf.spawn.SpawnMemo;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public abstract class SpawnMemoLevelMixin implements SpawnMemo.Holder {
    @Unique private final SpawnMemo techperf$spawnMemo = new SpawnMemo();

    @Override
    public SpawnMemo techperf$spawnMemo() { return this.techperf$spawnMemo; }
}
