// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.thread.BlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Code running for a level on its own thread is still "on the server thread" as far as vanilla is concerned (tasks
 * posted with server.execute run straight away, as they would there), after the earlier levels are done.
 */
@Mixin(BlockableEventLoop.class)
public abstract class DimEventLoopMixin {
    @com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "isSameThread", at = @At("RETURN"))
    private boolean techperf$laneIsServerThread(boolean same) {
        if (same || !DimThreads.concurrentPhase || !((Object) this instanceof MinecraftServer) || !DimThreads.isLaneThread()) return same;
        if (dev.techperf.compat.ArcadeBridge.PRESENT && DimThreads.calledFromArcadeBlockChanged() && dev.techperf.compat.ArcadeBridge.blockChangedUnheard()) {
            DimThreads.arcadeSkips++;
            return true;      // the unheard event is dropped by ArcadeEventsMixin; nothing runs on the server's behalf
        }
        // Server Replay asks this for every packet, only to choose how to look up the player's recorder. The recorder
        // itself takes a lock (ReplayRecorderMixin), or levels run in order while anything is being recorded (ModGuards).
        if (dev.techperf.dim.ModGuards.replayGuarded() && DimThreads.calledFromReplayPacket()) { DimThreads.arcadeAsync++; return true; }
        if (DimThreads.IN_POI.get() != null) { DimThreads.poiInline++; return true; }
        DimThreads.shared("serverThread");
        return true;
    }
}
