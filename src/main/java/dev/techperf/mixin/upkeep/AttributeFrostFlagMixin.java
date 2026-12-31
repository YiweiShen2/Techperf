// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.upkeep;

import dev.techperf.upkeep.FrostFlag;
import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Keeps "does modifierById hold the powder-snow id" up to date after every write to modifierById. */
@Mixin(AttributeInstance.class)
public abstract class AttributeFrostFlagMixin implements FrostFlag {
    @Shadow @Final private Map<Identifier, AttributeModifier> modifierById;
    @Unique private boolean techperf$frost;

    @Override public boolean techperf$mayHaveFrost() { return this.techperf$frost; }
    @Override public Map<Identifier, AttributeModifier> techperf$modifiers() { return this.modifierById; }

    @Inject(method = {"addModifier", "addOrUpdateTransientModifier", "removeModifiers", "replaceFrom", "apply"}, at = @At("RETURN"))
    private void techperf$recheck(CallbackInfo ci) {
        this.techperf$frost = this.modifierById.containsKey(FrostFlag.POWDER_SNOW);
    }

    @Inject(method = "removeModifier(Lnet/minecraft/resources/Identifier;)Z", at = @At("RETURN"))
    private void techperf$recheckRemove(Identifier id, org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<Boolean> cir) {
        this.techperf$frost = this.modifierById.containsKey(FrostFlag.POWDER_SNOW);
    }
}
