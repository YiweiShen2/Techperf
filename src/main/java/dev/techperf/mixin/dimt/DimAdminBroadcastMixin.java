// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Command feedback to operators and the server log: a level on its own thread waits for the earlier levels first, so chat order stays vanilla. */
@Mixin(CommandSourceStack.class)
public abstract class DimAdminBroadcastMixin {
    @Inject(method = "broadcastToAdmins", at = @At("HEAD"))
    private static void techperf$broadcast(net.minecraft.server.MinecraftServer server, net.minecraft.commands.CommandSource src, Component a, Component b, CallbackInfo ci) { DimThreads.shared("adminBroadcast"); }
}
