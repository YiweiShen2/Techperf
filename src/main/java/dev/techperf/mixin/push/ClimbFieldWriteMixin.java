// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import dev.techperf.push.IndexedEntity;
import dev.techperf.push.SectionIndex;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Every vanilla write of LivingEntity.lastClimbablePos (onClimbable sets it, checkFallDamage clears it on landing)
 * drops the SYNCED bit of the entity's climb memo, so the next cramming lookup that sees it writes the memo's value
 * again, exactly where vanilla's filter call would have. See SectionIndex.SYNCED.
 */
@Mixin(LivingEntity.class)
public abstract class ClimbFieldWriteMixin {
    @Inject(method = "onClimbable", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;lastClimbablePos:Ljava/util/Optional;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void techperf$climbWrite(CallbackInfoReturnable<Boolean> cir) { techperf$unsync(); }

    @Inject(method = "checkFallDamage", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;lastClimbablePos:Ljava/util/Optional;", opcode = org.objectweb.asm.Opcodes.PUTFIELD))
    private void techperf$landWrite(CallbackInfo ci) { techperf$unsync(); }

    private void techperf$unsync() {
        IndexedEntity ie = (IndexedEntity) this;
        SectionIndex idx = ie.techperf$index();
        if (idx != null && idx.active) idx.unsync(ie);
    }
}
