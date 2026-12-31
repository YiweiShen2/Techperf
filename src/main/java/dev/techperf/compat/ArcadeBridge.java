// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

/**
 * Server Replay's Arcade library fires a block-changed event on every block change and first asks whether it is on the
 * server thread, which made a dimension on its own thread wait for the overworld at its first block change. When
 * nothing listens to that event (Server Replay is not recording) the event does nothing, so the dimension can go on.
 */
public final class ArcadeBridge {
    private ArcadeBridge() {}
    public static final boolean PRESENT = net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("server-replay")
            && !Boolean.getBoolean("techperf.noArcadeSkip");
    private static Class<?> blockChanged;
    private static ArcadeUnheard handler;

    static {
        if (PRESENT) try {
            blockChanged = Class.forName("net.casual.arcade.events.server.level.LevelBlockChangedEvent");
            Object h = Class.forName("net.casual.arcade.events.GlobalEventHandler").getField("Server").get(null);
            if (h instanceof ArcadeUnheard u) handler = u;
        } catch (Throwable ignored) { }
    }

    private static Object events;
    private static Class<?> entityTick;
    private static java.lang.reflect.Method listenersFor;
    private static java.util.Collection<?> registries, injected;

    /** Whether nothing listens to the entity tick events that Arcade's event library fires for every entity. */
    public static boolean itemTickUnheard() {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("arcade-event-registry")) return true;
        try {
            if (events == null) {
                entityTick = Class.forName("net.casual.arcade.events.server.entity.EntityTickEvent");
                Class<?> handler = Class.forName("net.casual.arcade.events.GlobalEventHandler");
                listenersFor = Class.forName("net.casual.arcade.events.ListenerProvider").getMethod("getListenersFor", Class.class);
                Object h = handler.getField("Server").get(null);
                registries = field(handler, h, "registries");
                injected = field(handler, h, "injected");
                events = h;
            }
            if (!injected.isEmpty() || !((java.util.Collection<?>) listenersFor.invoke(events, entityTick)).isEmpty()) return false;
            for (Object p : registries) if (!((java.util.Collection<?>) listenersFor.invoke(p, entityTick)).isEmpty()) return false;
            return true;
        } catch (ClassNotFoundException e) {
            return entityTick == null;      // a version without entity tick events
        } catch (ReflectiveOperationException | RuntimeException e) { return false; }
    }

    private static java.util.Collection<?> field(Class<?> c, Object o, String name) throws ReflectiveOperationException {
        java.lang.reflect.Field f = c.getDeclaredField(name);
        f.setAccessible(true);
        return (java.util.Collection<?>) f.get(o);
    }

    public static boolean blockChangedUnheard() {
        return handler != null && blockChanged != null && handler.techperf$isUnheard(blockChanged);
    }
}
