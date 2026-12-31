// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.techperf.compat.ArcadeListeners;
import dev.techperf.dim.DimThreads;
import net.casual.arcade.events.EventListener;
import net.casual.arcade.events.GlobalEventHandler;
import net.casual.arcade.events.common.Event;
import net.casual.arcade.events.threading.AsyncEvent;
import net.casual.arcade.events.threading.ThreadingStrategy;
import net.minecraft.util.thread.ReentrantBlockableEventLoop;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Server Replay 3.7 (Arcade 0.15) fires an event for every packet sent and every entity created, and asks whether it
 * is on the server thread before running the listeners. On a level's own thread that question waits for the earlier
 * levels, about once per level per tick. Arcade marks these events as safe on any thread ({@link AsyncEvent}) and runs
 * their listeners on the thread that fired them, so the answer only matters to a listener that asks for the main thread.
 * The wait therefore moves to just before such a listener. Entities being added to or removed from a level are treated
 * the same way, except that Arcade's own listener for them only acts on players and is not waited for with other
 * entities. All other events wait as before.
 */
@Pseudo
@Mixin(value = GlobalEventHandler.class, remap = false)
public abstract class ArcadeAsyncEventMixin {
    @WrapOperation(method = "getMainThreadExecutor", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/util/thread/ReentrantBlockableEventLoop;isSameThread()Z"))
    private boolean techperf$askLater(ReentrantBlockableEventLoop<?> loop, Operation<Boolean> original, @Local(argsOnly = true) Event event) {
        if (loop instanceof net.minecraft.server.MinecraftServer && DimThreads.isLaneThread()
                && (event instanceof AsyncEvent || ArcadeListeners.isNonPlayerTracking(event))) {
            DimThreads.arcadeAsync++;
            return true;
        }
        return original.call(loop);
    }

    @WrapOperation(method = "broadcast(Lnet/casual/arcade/events/common/Event;J)V", remap = false,
            at = @At(value = "INVOKE", target = "Lnet/casual/arcade/events/threading/ThreadingStrategy;get(Lnet/casual/arcade/events/common/Event;)Lnet/casual/arcade/events/threading/ThreadingStrategy$Option;"))
    private ThreadingStrategy.Option techperf$waitForMainListener(ThreadingStrategy strategy, Event event, Operation<ThreadingStrategy.Option> original, @Local EventListener<?> listener) {
        ThreadingStrategy.Option option = original.call(strategy, event);
        if (option != ThreadingStrategy.Option.UseCurrentThread && DimThreads.isLaneThread()
                && !(ArcadeListeners.isNonPlayerTracking(event) && ArcadeListeners.ignoresNonPlayers(listener))) DimThreads.shared("serverThread");
        return option;
    }
}
