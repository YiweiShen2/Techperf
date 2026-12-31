// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import java.util.Set;
import net.casual.arcade.events.GlobalEventHandler;
import net.casual.arcade.events.InjectedListenerProvider;
import net.casual.arcade.events.ListenerProvider;
import net.casual.arcade.events.common.Event;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;

/**
 * Server Replay's event library fires events for every entity tick, every spawn attempt and every level tick (about
 * 2% of a busy server's tick), and first asks whether it is on the server thread, which also makes a level ticking
 * on its own thread wait for the others. When nothing listens to an event the broadcast does nothing at all, so it is
 * skipped. With listeners it runs exactly as before. Applied only when Server Replay is installed.
 */
@Pseudo
@Mixin(value = GlobalEventHandler.class, remap = false)
public abstract class ArcadeEventsMixin implements dev.techperf.compat.ArcadeUnheard {
    @org.spongepowered.asm.mixin.Unique private static final boolean ON = !Boolean.getBoolean("techperf.noArcadeSkip");
    @Shadow @Final private ObjectSet<ListenerProvider> registries;
    @Shadow @Final private ObjectSet<InjectedListenerProvider> injected;

    @WrapMethod(method = "broadcast(Lnet/casual/arcade/events/common/Event;Ljava/util/Set;)V", remap = false, require = 0)
    private <T extends Event> void techperf$skipUnheard(T event, Set<String> phases, Operation<Void> original) {
        if (ON && techperf$unheard(event.getClass())) return;
        original.call(event, phases);
    }

    @Override
    @SuppressWarnings("unchecked")
    public boolean techperf$isUnheard(Class<?> type) { return techperf$unheard((Class<? extends Event>) type); }

    /** Event type -> (generation << 1 | unheard). Only cached while every provider is one whose changes bump ArcadeGen. */
    @org.spongepowered.asm.mixin.Unique private static final java.util.concurrent.ConcurrentHashMap<Class<?>, Long> techperf$cache = new java.util.concurrent.ConcurrentHashMap<>();

    private boolean techperf$unheard(Class<? extends Event> type) {
        int gen = dev.techperf.compat.ArcadeGen.GEN;
        Long c = techperf$cache.get(type);
        if (c != null && (int) (c >>> 1) == gen) {
            dev.techperf.compat.ArcadeGen.cacheHits++;
            boolean cached = (c & 1L) != 0;
            if (dev.techperf.util.Verify.ON) dev.techperf.util.Verify.check("arcade.unheardCache", cached == techperf$unheard0(type), type.getName());
            return cached;
        }
        boolean r = techperf$unheard0(type);
        if (techperf$cacheable()) techperf$cache.put(type, ((long) gen << 1) | (r ? 1L : 0L));
        return r;
    }

    /** Every registered provider is a type whose listener changes are seen (GlobalEventHandler, SimpleListenerRegistry,
     * single-listener providers, Arcade's registry handler), and nothing injected. */
    private boolean techperf$cacheable() {
        synchronized (this.injected) { if (!this.injected.isEmpty()) return false; }
        synchronized (this.registries) {
            for (ListenerProvider p : this.registries) {
                String n = p.getClass().getName();
                if (!(p instanceof net.casual.arcade.events.SimpleListenerRegistry) && !(p instanceof net.casual.arcade.events.SingleListenerProvider)
                        && !(p instanceof GlobalEventHandler) && !n.equals("net.casual.arcade.events.server.registry.RegistryEventHandler")) return false;
            }
        }
        return true;
    }

    private boolean techperf$unheard0(Class<? extends Event> type) {
        if (!((GlobalEventHandler) (Object) this).getListenersFor(type).isEmpty()) return false;
        synchronized (this.injected) { if (!this.injected.isEmpty()) return false; }
        synchronized (this.registries) {
            for (ListenerProvider p : this.registries) if (!p.getListenersFor(type).isEmpty()) return false;
        }
        return true;
    }
}
