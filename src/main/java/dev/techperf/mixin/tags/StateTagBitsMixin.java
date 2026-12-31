// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.tags;

import dev.techperf.tags.StateTagBits;
import net.minecraft.world.level.block.state.BlockBehaviour;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

/** Storage for StateTagBits on every block state. */
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class StateTagBitsMixin implements StateTagBits.Holder {
    @Unique private volatile int techperf$bits;
    @Override public int techperf$tagBits() { return techperf$bits; }
    @Override public void techperf$setTagBits(int v) { techperf$bits = v; }
    @Unique private volatile int techperf$leaf;
    @Override public int techperf$leafDist() { return techperf$leaf; }
    @Override public void techperf$setLeafDist(int v) { techperf$leaf = v; }
}
