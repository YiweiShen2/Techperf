// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.dim.DimThreads;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerCommonPacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sending a packet asks whether it is on the server thread only to decide whether to flush the connection now or at
 * the end of the tick. A dimension ticking on its own thread counts as the server thread here (flush at the end of the
 * tick, as vanilla does) without waiting for the other dimensions: Connection.send is thread-safe.
 */
@Mixin(ServerCommonPacketListenerImpl.class)
public abstract class DimPacketSendMixin {
    @WrapOperation(method = "send(Lnet/minecraft/network/protocol/Packet;Lio/netty/channel/ChannelFutureListener;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/server/MinecraftServer;isSameThread()Z"), require = 0)
    private boolean techperf$laneSend(MinecraftServer server, Operation<Boolean> original) {
        if (DimThreads.isLaneThread()) { DimThreads.packetSends++; return true; }
        return original.call(server);
    }
}
