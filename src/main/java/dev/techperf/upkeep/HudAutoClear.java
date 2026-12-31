// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.upkeep;

import dev.techperf.util.Verify;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

/**
 * Every N minutes, unsubscribes every online player from Carpet HUD (tab-list) loggers such as /log tps or mobcaps.
 * Chat loggers (tnt, projectiles, ...) are left alone. N comes from -Dtechperf.hudClearMinutes or hudClearMinutes in
 * config/techperf.properties (default 10, 0 = off). Uses Carpet through reflection, so it does nothing without Carpet.
 */
public final class HudAutoClear {
    private HudAutoClear() {}

    private static final int MINUTES = minutes();
    private static final long PERIOD = Long.getLong("techperf.hudClearTicks", MINUTES * 60L * 20L);
    private static Method getSubs, getLogger, unsub;
    private static Class<?> hudClass;
    private static boolean ready, failed;
    public static long cleared;

    private static int minutes() {
        String s = System.getProperty("techperf.hudClearMinutes");
        if (s == null) {
            Path f = FabricLoader.getInstance().getConfigDir().resolve("techperf.properties");
            Properties p = new Properties();
            if (Files.isRegularFile(f)) try (Reader r = Files.newBufferedReader(f)) { p.load(r); } catch (Exception ignored) {}
            s = p.getProperty("hudClearMinutes", "10");
        }
        try { return Math.max(0, Integer.parseInt(s.trim())); } catch (NumberFormatException e) { return 10; }
    }

    private static boolean init() {
        if (ready) return true;
        if (failed) return false;
        try {
            Class<?> reg = Class.forName("carpet.logging.LoggerRegistry");
            getSubs = reg.getMethod("getPlayerSubscriptions", String.class);
            getLogger = reg.getMethod("getLogger", String.class);
            unsub = reg.getMethod("unsubscribePlayer", String.class, String.class);
            hudClass = Class.forName("carpet.logging.HUDLogger");
            ready = true;
            Verify.LOG.info("[techperf] Carpet HUD loggers will be cleared every {} minutes (hudClearMinutes)", MINUTES);
        } catch (Throwable t) { failed = true; Verify.LOG.warn("[techperf] HUD auto-clear off: {}", t.toString()); }
        return ready;
    }

    public static void tick(MinecraftServer server, int tick) {
        if (PERIOD <= 0 || tick % PERIOD != 0) return;
        if (Verify.ON) Verify.LOG.info("[techperf] HUD clear tick {}", tick);
        if (!init()) return;
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            String name = p.getScoreboardName();
            try {
                Map<?, ?> subs = (Map<?, ?>) getSubs.invoke(null, name);
                if (Verify.ON) Verify.LOG.info("[techperf] HUD subs of {}: {}", name, subs);
                if (subs == null || subs.isEmpty()) continue;
                List<String> hud = new ArrayList<>();
                for (Object k : subs.keySet()) {
                    Object lg = getLogger.invoke(null, k);
                    if (hudClass.isInstance(lg)) hud.add((String) k);
                }
                for (String k : hud) unsub.invoke(null, name, k);
                if (!hud.isEmpty()) {
                    cleared += hud.size();
                    Verify.LOG.info("[techperf] cleared HUD loggers {} for {}", hud, name);
                    p.sendSystemMessage(Component.literal("[TechPerf] Cleared your HUD loggers (" + String.join(", ", hud) + ") to save server time. Turn one back on with /log <name>."));
                }
            } catch (Throwable t) {
                Verify.LOG.warn("[techperf] HUD clear failed for {}: {}", name, t.toString());
            }
        }
    }
}
