// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.collide;

import dev.techperf.collide.CollideCache;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(Block.class)
public class BlockStaticFlagMixin implements CollideCache.StaticFlag {
    @Unique private byte techperf$static;
    @Override public byte techperf$staticFlag() { return techperf$static; }
    @Override public void techperf$setStaticFlag(byte v) { techperf$static = v; }
}
