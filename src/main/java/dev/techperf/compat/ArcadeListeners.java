// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import java.lang.reflect.Field;
import java.util.concurrent.ConcurrentHashMap;
import net.casual.arcade.events.EventListener;
import net.casual.arcade.events.common.Event;
import net.casual.arcade.events.server.entity.EntityStartTrackingEvent;
import net.casual.arcade.events.server.entity.EntityStopTrackingEvent;
import net.minecraft.server.level.ServerPlayer;

/** What is known about Arcade's own listeners. Only used by ArcadeAsyncEventMixin, so only loaded with Arcade 0.15 or later. */
public final class ArcadeListeners {
    private ArcadeListeners() {}
    private static final String OBSERVERS = "net.casual.arcade.observer.extensions.LevelObserversExtension";
    private static final ConcurrentHashMap<EventListener<?>, Boolean> PLAYERS_ONLY = new ConcurrentHashMap<>();

    /** A mob, item or other non-player entity being added to or removed from a level. */
    public static boolean isNonPlayerTracking(Event event) {
        if (event instanceof EntityStartTrackingEvent e) return !(e.getEntity() instanceof ServerPlayer);
        if (event instanceof EntityStopTrackingEvent e) return !(e.getEntity() instanceof ServerPlayer);
        return false;
    }

    /** Arcade's level observers: their tracking listeners return at once unless the entity is a player. */
    public static boolean ignoresNonPlayers(EventListener<?> listener) {
        return PLAYERS_ONLY.computeIfAbsent(listener, l -> {
            try {
                Field f = l.getClass().getDeclaredField("listener");
                f.setAccessible(true);
                return f.get(l).getClass().getName().startsWith(OBSERVERS);
            } catch (ReflectiveOperationException | RuntimeException e) {
                return false;      // someone else's listener: wait for the earlier levels as before
            }
        });
    }
}
