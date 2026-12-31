// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.mojang.brigadier.ParseResults;
import dev.techperf.dim.DimThreads;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Commands can touch anything. From a lane they wait for earlier levels; from the server thread mid-overlap they are caught. */
@Mixin(Commands.class)
public abstract class DimCommandsMixin {
    @Inject(method = "performCommand", at = @At("HEAD"))
    private static void techperf$command(CommandSourceStack src, net.minecraft.commands.ParseBox.Result p, String s, CallbackInfo ci) {
        if (DimThreads.inLocalCommand()) return;   // a command block's level-local command: touches only its own level
        DimThreads.shared("command");
        DimThreads.serverThreadHazard("command");
    }
}
