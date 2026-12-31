// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.cmd;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.cmd.FeatureLookup;
import net.minecraft.commands.ParseContext;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.flag.FeatureFlagSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** See {@link FeatureLookup}. */
@Mixin(ParseContext.class)
public interface ParseContextMixin {
    @WrapOperation(method = "of*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/core/HolderLookup$Provider;filterFeatures(Lnet/minecraft/world/flag/FeatureFlagSet;)Lnet/minecraft/core/HolderLookup$Provider;"))
    private static HolderLookup.Provider techperf$keep(HolderLookup.Provider source, FeatureFlagSet flags, Operation<HolderLookup.Provider> original) {
        return FeatureLookup.get(source, flags, () -> original.call(source, flags));
    }
}
