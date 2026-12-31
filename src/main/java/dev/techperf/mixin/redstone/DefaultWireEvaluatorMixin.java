// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.redstone;

import dev.techperf.redstone.WireMemo;
import dev.techperf.util.Verify;
import java.util.HashSet;
import java.util.Iterator;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneWireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.DefaultRedstoneWireEvaluator;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.level.redstone.RedstoneWireEvaluator;
import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * When a dust changes power, vanilla puts the dust and its 6 neighbours into a fresh HashSet and updates around each in
 * the set's iteration order. That order is fully determined by the positions' hash codes (7 entries in a 16-bucket
 * table, no resize), so it is computed directly here, without building the set. Same positions, same order.
 */
@Mixin(DefaultRedstoneWireEvaluator.class)
public abstract class DefaultWireEvaluatorMixin extends RedstoneWireEvaluator {
    protected DefaultWireEvaluatorMixin(RedstoneWireBlock b) { super(b); }

    @Shadow protected abstract int calculateTargetStrength(Level level, BlockPos pos);

    @Unique private static final boolean ENABLED = !Boolean.getBoolean("techperf.noWireSetOrder");
    @Unique private static final Direction[] DIRS = Direction.values();

    @Inject(method = "updatePowerStrength", at = @At("HEAD"), cancellable = true)
    private void techperf$update(Level level, BlockPos pos, BlockState state, @Nullable Orientation orientation, boolean added, CallbackInfo ci) {
        if (!ENABLED) return;
        ci.cancel();
        int power = this.techperf$target(level, pos);
        if (state.getValue(RedstoneWireBlock.POWER) == power) return;
        if (level.getBlockState(pos) == state) level.setBlock(pos, state.setValue(RedstoneWireBlock.POWER, power), 2);
        BlockPos[] p = new BlockPos[7];
        int[] bucket = new int[7];
        p[0] = pos;
        for (int i = 0; i < 6; i++) p[i + 1] = pos.relative(DIRS[i]);
        for (int i = 0; i < 7; i++) { int h = p[i].hashCode(); bucket[i] = (h ^ (h >>> 16)) & 15; }
        // stable insertion sort by bucket: within a bucket HashMap keeps insertion order
        for (int i = 1; i < 7; i++) {
            BlockPos q = p[i]; int b = bucket[i]; int j = i - 1;
            while (j >= 0 && bucket[j] > b) { p[j + 1] = p[j]; bucket[j + 1] = bucket[j]; j--; }
            p[j + 1] = q; bucket[j + 1] = b;
        }
        if (Verify.ON) {
            HashSet<BlockPos> set = new HashSet<>();
            set.add(pos);
            for (Direction d : DIRS) set.add(pos.relative(d));
            Iterator<BlockPos> it = set.iterator();
            boolean same = true;
            for (int i = 0; i < 7; i++) if (!it.next().equals(p[i])) same = false;
            Verify.check("redstone.wireSetOrder", same, pos);
        }
        for (int i = 0; i < 7; i++) level.updateNeighborsAt(p[i], this.wireBlock);
    }

    /** calculateTargetStrength, with the part that does not come from dust remembered during a cascade. */
    @Unique private int techperf$target(Level level, BlockPos pos) {
        if (!WireMemo.ON || !(level instanceof WireMemo.Holder h) || !WireMemo.usable())
            return this.calculateTargetStrength(level, pos);
        WireMemo memo = h.techperf$wireMemo();
        if (!memo.running()) return this.calculateTargetStrength(level, pos);
        long key = pos.asLong();
        int block = memo.get(key);
        if (block < 0) memo.put(key, block = this.getBlockSignal(level, pos));
        else if (Verify.ON) WireMemo.check(level, pos, block, this.getBlockSignal(level, pos));
        int r = block == 15 ? 15 : Math.max(block, this.getIncomingWireSignal(level, pos));
        if (Verify.ON) Verify.check("redstone.wireTarget", r == this.calculateTargetStrength(level, pos), pos);
        return r;
    }
}
