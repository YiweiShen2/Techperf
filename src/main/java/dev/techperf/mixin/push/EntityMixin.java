// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import dev.techperf.push.IndexedEntity;
import dev.techperf.push.SectionIndex;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Entity.class)
public class EntityMixin implements IndexedEntity {
    @Unique private SectionIndex techperf$idx;
    @Unique private long techperf$seqNo;
    @Unique private int techperf$cellNo = -1;
    @Unique private int techperf$slotNo = -1;

    @Override public SectionIndex techperf$index() { return this.techperf$idx; }
    @Override public void techperf$setIndex(SectionIndex idx) { this.techperf$idx = idx; }
    @Override public long techperf$seq() { return this.techperf$seqNo; }
    @Override public void techperf$setSeq(long seq) { this.techperf$seqNo = seq; }
    @Override public int techperf$cell() { return this.techperf$cellNo; }
    @Override public void techperf$setCell(int cell) { this.techperf$cellNo = cell; }
    @Override public int techperf$slot() { return this.techperf$slotNo; }
    @Override public void techperf$setSlot(int slot) { this.techperf$slotNo = slot; }

    @Unique private void techperf$forget() {
        SectionIndex idx = this.techperf$idx;
        if (idx != null && idx.active) idx.invalidate(this);
    }
    // Where vanilla clears the cached inBlockState (isPushable reads it through onClimbable).
    // setPosRaw clears it on a block-position change (the mob also changes which block it can be affected by).
    @Inject(method = "setPosRaw", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/Entity;inBlockState:Lnet/minecraft/world/level/block/state/BlockState;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void techperf$inBlockCleared(CallbackInfo ci) { this.techperf$forget(); }
    // baseTick clears it every tick; with PushMemo.KEEP the memo is only stored when it matches the live block, and
    // block changes drop it, so the re-read gives the same answer.
    @Inject(method = "baseTick", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/Entity;inBlockState:Lnet/minecraft/world/level/block/state/BlockState;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void techperf$inBlockReread(CallbackInfo ci) { if (!dev.techperf.push.PushMemo.KEEP) this.techperf$forget(); }
    @Inject(method = "setPosRaw", at = @At("TAIL"))
    private void techperf$posStored(double x, double y, double z, CallbackInfo ci) {
        SectionIndex idx = this.techperf$idx;
        if (idx != null && idx.active) idx.position(this, x, z);
    }
    @Inject(method = {"setRemoved", "unsetRemoved", "setUUID"}, at = @At("HEAD"))
    private void techperf$stateChanged(CallbackInfo ci) { this.techperf$forget(); }

    // ModifyVariable instead of Inject: no CallbackInfo allocation on this very hot setter.
    @org.spongepowered.asm.mixin.injection.ModifyVariable(method = "setBoundingBox", at = @At("HEAD"), argsOnly = true)
    private AABB techperf$moved(AABB bb) {
        SectionIndex idx = this.techperf$idx;
        if (idx != null && idx.active) idx.moved((Entity) (Object) this, bb);
        return bb;
    }
}
