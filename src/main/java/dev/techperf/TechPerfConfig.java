// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf;

import dev.techperf.util.Verify;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.fabricmc.loader.api.FabricLoader;

/**
 * config/techperf.properties. The startup flag -Dtechperf.dimThreads=true|false, when given, wins over the file at
 * startup; /techperf dimThreads on|off changes the running server and writes the file.
 */
public final class TechPerfConfig {
    private TechPerfConfig() {}

    private static final String KEY = "dimThreads";

    /** Not for other mods to change: without these, results could differ from vanilla. */
    private static final java.util.Set<String> OURS = java.util.Set.of("noModCheck", "noModGuards", "noRefCheck", "noPortalDefer", "noCommandBlockDefer");

    /**
     * Single features can be turned off without a startup flag, before any of them is used: with a line such as
     * noFreeSpace=true in the config file, or by another mod with "custom": {"techperf:options": {"noFreeSpace": true}}
     * in its fabric.mod.json. The names are those of the startup flags. A flag wins over the file, the file over mods.
     */
    public static void applyOptions() {
        Properties p = new Properties();
        Path f = file();
        if (Files.isRegularFile(f)) {
            try (Reader r = Files.newBufferedReader(f)) { p.load(r); }
            catch (IOException | IllegalArgumentException e) { Verify.LOG.warn("[techperf] could not read {}: {}", f, e.toString()); }
        }
        java.util.Set<String> off = new java.util.TreeSet<>();
        for (String k : p.stringPropertyNames()) {
            if (!k.startsWith("no") || System.getProperty("techperf." + k) != null) continue;
            boolean v = Boolean.parseBoolean(p.getProperty(k).trim());
            System.setProperty("techperf." + k, Boolean.toString(v));
            if (v) off.add(k);
        }
        for (net.fabricmc.loader.api.ModContainer m : FabricLoader.getInstance().getAllMods()) try {
            var o = m.getMetadata().getCustomValue("techperf:options");
            if (o == null) continue;
            for (var e : o.getAsObject()) {
                String k = e.getKey();
                if (!k.startsWith("no") || OURS.contains(k) || !e.getValue().getAsBoolean() || System.getProperty("techperf." + k) != null) continue;
                System.setProperty("techperf." + k, "true");
                off.add(k + " (by " + m.getMetadata().getId() + ")");
            }
        } catch (RuntimeException e) { Verify.LOG.warn("[techperf] {} has techperf:options that can't be read: {}", m.getMetadata().getId(), e.toString()); }
        if (!off.isEmpty()) Verify.LOG.info("[techperf] turned off by the config file or another mod: {}", String.join(", ", off));
    }

    private static Path file() { return FabricLoader.getInstance().getConfigDir().resolve("techperf.properties"); }

    public static boolean dimThreadsForcedByFlag() { return System.getProperty("techperf.dimThreads") != null; }

    public static boolean dimThreads() {
        if (dimThreadsForcedByFlag()) return Boolean.getBoolean("techperf.dimThreads");
        Properties p = new Properties();
        Path f = file();
        if (Files.isRegularFile(f)) {
            try (Reader r = Files.newBufferedReader(f)) { p.load(r); }
            catch (IOException | IllegalArgumentException e) { Verify.LOG.warn("[techperf] could not read {}: {}", f, e.toString()); }
        }
        return Boolean.parseBoolean(p.getProperty(KEY, "false").trim());
    }

    /** relaxedIds: entity ids come from per-dimension blocks so nether/end never wait to create entities. */
    public static boolean relaxedIds() { return flag("relaxedIds", "techperf.dimThreadsRelaxedIds"); }
    public static boolean fast() { return flag("fast", "techperf.dimThreadsFast"); }
    public static boolean relaxedOwners() { return flag("relaxedOwners", "techperf.dimThreadsRelaxedOwners"); }

    private static boolean flag(String key, String prop) {
        if (System.getProperty(prop) != null) return Boolean.getBoolean(prop);
        Properties p = new Properties();
        Path f = file();
        if (Files.isRegularFile(f)) {
            try (Reader r = Files.newBufferedReader(f)) { p.load(r); }
            catch (IOException | IllegalArgumentException e) { Verify.LOG.warn("[techperf] could not read {}: {}", f, e.toString()); }
        }
        return Boolean.parseBoolean(p.getProperty(key, "false").trim());
    }

    public static boolean save(String key, boolean value) {
        Path f = file();
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(f)) try (Reader r = Files.newBufferedReader(f)) { p.load(r); }
            p.setProperty(key, Boolean.toString(value));
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f)) { p.store(w, "TechPerf settings (/techperf dimThreads on|off, /techperf relaxedIds on|off)"); }
            return true;
        } catch (IOException | IllegalArgumentException e) {
            Verify.LOG.warn("[techperf] could not write {}: {}", f, e.toString());
            return false;
        }
    }

    /** Saves the setting; returns false if the file could not be written. */
    public static boolean saveDimThreads(boolean value) {
        Path f = file();
        Properties p = new Properties();
        try {
            if (Files.isRegularFile(f)) try (Reader r = Files.newBufferedReader(f)) { p.load(r); }
            p.setProperty(KEY, Boolean.toString(value));
            Files.createDirectories(f.getParent());
            try (Writer w = Files.newBufferedWriter(f)) {
                p.store(w, "TechPerf settings. dimThreads: run the nether and the End on their own cores when it is exactly vanilla-safe (/techperf dimThreads on|off)");
            }
            return true;
        } catch (IOException | IllegalArgumentException e) {
            Verify.LOG.warn("[techperf] could not write {}: {}", f, e.toString());
            return false;
        }
    }
}
