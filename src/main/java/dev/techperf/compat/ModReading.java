// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import dev.techperf.dim.ModTurn;
import dev.techperf.util.Verify;
import java.io.IOException;
import java.io.InputStream;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.api.EnvType;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;

/**
 * Which of the installed mods dimension threads can run with. Mods on no list are read by {@link StateScan}. Those that
 * keep something all dimensions share get guards ({@link ModTurn}) added to their classes; that is only possible before
 * the classes load, so it happens at the start, when dimension threads are switched on in the settings.
 *
 * Runs before the game's classes may be loaded: nothing here may touch one.
 */
public final class ModReading {
    private ModReading() {}

    private static final java.util.Set<String> KNOWN = java.util.Set.of("minecraft", "java", "fabricloader", "mixinextras",
            "fabric-api", "lithium", "carpet", "carpet-tis-addition", "techperf", "ferritecore", "krypton", "spark",
            // Reviewed: their tick-time hooks only touch the level they run in, or settings changed by commands.
            "servercore", "vmp", "scalablelux", "servux", "syncmatica", "axiom", "carpet-ams-addition", "voicechat",
            "xaeroworldmap", "invview", "nochatrestrictions", "fabric-language-kotlin",
            // ModernFix(-mVUS): its default-on mixins are start-up, memory or per-level only.
            "modernfix",
            // Dragon Drops Elytra: a Collective loot event in the End's own tick. Statistics Updater: a command only.
            "dragondropselytra", "statisticsupdater",
            // Block_Legend001's Craftable Enchanted Golden Apple: a recipe and an empty initializer.
            "craftableenchantedgoldenapple",
            // GCA's outer jar: no code of its own. Optional Axiom: changes only what the server asks of joining players.
            "gca_wrapper", "optional-axiom",
            // Dragon Elytra Inventory: gives the killer an elytra in the dragon's own level.
            "dragon-elytra-inventory",
            // Advanced Shulkerboxes: opens the box in a player's hand when they use it; touches only that player's item.
            "shulkerbox", "stacked-shulker-display",
            // Reviewed, with a guard in ModGuards.
            "collective", "gca", "server-replay", "vanish", "smp-pvp-bot", "pvptraining", "layerbot", "builderbot");

    /** Client-only mods (rendering, UI, minimaps, config screens): they don't run code in the server tick. */
    private static final java.util.Set<String> CLIENT_ONLY = java.util.Set.of("sodium", "immediatelyfast", "litematica", "malilib",
            "iris", "sodium-extra", "reeses-sodium-options", "entityculling", "modmenu", "lambdynlights", "continuity", "indium",
            "xaerominimap", "betterf3", "zoomify", "cloth-config", "yet_another_config_lib_v3", "debugify");

    private static final java.util.Set<String> ALLOWED_BY_FLAG = java.util.Set.of(System.getProperty("techperf.dimThreadsAllow", "").split("\\s*,\\s*"));

    /** A library: other mods may run its code. */
    private static boolean usedByOthers(ModContainer m) {
        if (m.getContainingMod().isPresent()) return true;
        for (ModContainer o : FabricLoader.getInstance().getAllMods()) for (net.fabricmc.loader.api.metadata.ModDependency d : o.getMetadata().getDependencies())
            if (d.getKind().isPositive() && d.getModId().equals(m.getMetadata().getId())) return true;
        return false;
    }

    /** A mod with no mixins and no code that runs on the server (recipes, loot tables, tags): it can't run during a tick. */
    private static boolean dataOnly(ModContainer m) {
        if (usedByOthers(m)) return false;
        try {
            java.util.Optional<java.nio.file.Path> p = m.findPath("fabric.mod.json");
            if (p.isEmpty()) return false;
            com.google.gson.JsonObject o;
            try (java.io.Reader r = java.nio.file.Files.newBufferedReader(p.get())) { o = com.google.gson.JsonParser.parseReader(r).getAsJsonObject(); }
            if (o.has("mixins") && !(o.get("mixins").isJsonArray() && o.getAsJsonArray("mixins").isEmpty())) return clientOnlyMixins(m, o);
            if (o.has("accessWidener") || o.has("jars")) return false;
            if (o.has("entrypoints")) {
                for (java.util.Map.Entry<String, com.google.gson.JsonElement> e : o.getAsJsonObject("entrypoints").entrySet()) {
                    String k = e.getKey();
                    boolean clientOnly = k.equals("client") || k.equals("modmenu") || k.equals("rei_client") || k.equals("emi") || k.equals("jei_mod_plugin");
                    if (!clientOnly && !(e.getValue().isJsonArray() && e.getValue().getAsJsonArray().isEmpty())) return false;
                }
            }
            Verify.LOG.info("[techperf] dimension threading: {} has no code that runs on the server, allowed", m.getMetadata().getId());
            return true;
        } catch (Throwable t) { return false; }
    }
    /** Every mixin config is client-only (only a "client" list, or declared with environment "client"), there are no
     *  main/server entrypoints and no access widener: nothing of the mod is applied on a dedicated or integrated server tick. */
    private static boolean clientOnlyMixins(ModContainer m, com.google.gson.JsonObject o) {
        try {
            if (o.has("accessWidener")) return false;
            if (o.has("entrypoints")) {
                com.google.gson.JsonObject ep = o.getAsJsonObject("entrypoints");
                for (String k : new String[]{"main", "server"})
                    if (ep.has(k) && !(ep.get(k).isJsonArray() && ep.getAsJsonArray(k).isEmpty())) return false;
            }
            com.google.gson.JsonElement mx = o.get("mixins");
            if (!mx.isJsonArray()) return false;
            for (com.google.gson.JsonElement e : mx.getAsJsonArray()) {
                String cfg;
                if (e.isJsonPrimitive()) cfg = e.getAsString();
                else if (e.isJsonObject()) {
                    com.google.gson.JsonObject eo = e.getAsJsonObject();
                    if (eo.has("environment") && "client".equals(eo.get("environment").getAsString())) continue;
                    if (!eo.has("config")) return false;
                    cfg = eo.get("config").getAsString();
                } else return false;
                java.util.Optional<java.nio.file.Path> cp = m.findPath(cfg);
                if (cp.isEmpty()) return false;
                com.google.gson.JsonObject c;
                try (java.io.Reader r = java.nio.file.Files.newBufferedReader(cp.get())) { c = com.google.gson.JsonParser.parseReader(r).getAsJsonObject(); }
                for (String k : new String[]{"mixins", "server"})
                    if (c.has(k) && !(c.get(k).isJsonArray() && c.getAsJsonArray(k).isEmpty())) return false;
            }
            Verify.LOG.info("[techperf] dimension threading: {} has only client mixins, allowed", m.getMetadata().getId());
            return true;
        } catch (Throwable t) { return false; }
    }


    private static boolean allowedByName(String id) {
        return KNOWN.contains(id) || id.startsWith("fabric-") || CLIENT_ONLY.contains(id) || ALLOWED_BY_FLAG.contains(id) || Reviewed.LIBRARIES.contains(id) || Reviewed.MODS.contains(id);
    }
    /** On one of the lists, or a library packed inside such a mod. Other libraries are checked like mods. */
    private static boolean allowedByName(ModContainer m) {
        return allowedByName(m.getMetadata().getId()) || m.getContainingMod().isPresent() && allowedByName(m.getContainingMod().get().getMetadata().getId());
    }

    private static CompletableFuture<StateScan.Result> reader;
    private static boolean guardsIn, late;
    private static final Set<String> turns = new java.util.HashSet<>();
    /** Whether this mod's shared part ({@link Reviewed#TURNS}) waits for its turn. */
    public static boolean takesTurns(String mod) { return turns.contains(mod); }

    /** Before any game class or mixin is read, from our mixin plugin: reads the mods and adds the guards. */
    public static void early() {
        if (reader != null || !dev.techperf.TechPerfConfig.dimThreads() || Boolean.getBoolean("techperf.noModGuards")) return;
        StateScan.Result r = read();
        for (Map.Entry<String, Set<String>> e : Reviewed.TURNS.entrySet()) FabricLoader.getInstance().getModContainer(e.getKey()).ifPresent(m -> {
            Map<String, byte[]> done = new HashMap<>();
            try {
                for (String c : e.getValue()) try (InputStream in = Files.newInputStream(m.findPath(c + ".class").orElseThrow(() -> new IOException("no " + c)))) {
                    done.put(c.replace('/', '.'), StateScan.guardAll(in, e.getKey()));
                }
                install(new StateScan.Result(Map.of(), Map.of(), Map.of(), done));
                turns.add(e.getKey());
            } catch (Exception x) { Verify.LOG.info("[techperf] dimension threading: {} has changed: {}", e.getKey(), x.toString()); }
        });
        boolean collective = false;
        if (FabricLoader.getInstance().isModLoaded("collective")) try { r = collective(r); collective = true; }
        catch (Throwable t) { Verify.LOG.warn("[techperf] dimension threading: could not read Collective", t); }
        if (!r.classes().isEmpty()) {
            try { r = install(r); guardsIn = true; if (collective) turns.add("collective"); }
            catch (Throwable t) { Verify.LOG.warn("[techperf] dimension threading: could not add the guards for other mods", t); }
        }
        reader = CompletableFuture.completedFuture(new StateScan.Result(r.problems(), r.guarded(), r.risky(), Map.of()));
    }

    /** Adds the waits for Collective's shared tables, in Collective and in the mods built on it. */
    private static StateScan.Result collective(StateScan.Result r) throws IOException {
        Map<String, byte[]> all = new HashMap<>(r.classes());
        int before = all.size();
        for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
            String id = m.getMetadata().getId();
            if (!id.equals("collective") && m.getMetadata().getDependencies().stream().noneMatch(d -> d.getModId().equals("collective"))) continue;
            for (Path root : m.getRootPaths()) try (java.util.stream.Stream<Path> files = Files.walk(root)) {
                for (Path p : (Iterable<Path>) files::iterator) {
                    String n = root.relativize(p).toString();
                    if (!n.endsWith(".class") || n.contains("forge/")) continue;
                    String name = n.substring(0, n.length() - 6).replace('/', '.');
                    byte[] b = all.get(name), g = StateScan.guardCollective(b != null ? b : Files.readAllBytes(p), id);
                    if (g != null) all.put(name, g);
                }
            }
        }
        Verify.LOG.info("[techperf] dimension threading: Collective's shared tables wait for their turn ({} more classes)", all.size() - before);
        return new StateScan.Result(r.problems(), r.guarded(), r.risky(), all);
    }

    /**
     * A mixin config plugin that no other class can call: only Mixin uses it, one thread at a time under Mixin's own lock.
     */
    private static boolean onlyChoosesMixins(byte[] b) {
        org.objectweb.asm.tree.ClassNode n = new org.objectweb.asm.tree.ClassNode();
        new org.objectweb.asm.ClassReader(b).accept(n, org.objectweb.asm.ClassReader.SKIP_CODE);
        if (!n.interfaces.contains("org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin")) return false;
        int shared = org.objectweb.asm.Opcodes.ACC_STATIC;
        return n.methods.stream().noneMatch(m -> (m.access & shared) != 0 && (m.access & org.objectweb.asm.Opcodes.ACC_PRIVATE) == 0 && !m.name.equals("<clinit>"));
    }

    /**
     * Hands the loader our version of these classes. It looks there first for every class of the game and the mods, also
     * when it reads mixins.
     */
    @SuppressWarnings("unchecked")
    private static StateScan.Result install(StateScan.Result r) throws Exception {
        net.fabricmc.loader.impl.launch.FabricLauncher l = net.fabricmc.loader.impl.launch.FabricLauncherBase.getLauncher();
        Map<String, byte[]> classes = new HashMap<>(r.classes());
        Map<String, Set<String>> risky = new java.util.TreeMap<>(r.risky());
        // Something another mod already uses can't be changed any more: its state may be used out of order.
        for (String c : r.classes().keySet()) if (l.isClassLoaded(c)) {
            classes.remove(c);
            if (onlyChoosesMixins(r.classes().get(c))) continue;
            String own = StateScan.modOf(r.classes().get(c));
            Set<String> why = new java.util.TreeSet<>(risky.getOrDefault(own, Set.of()));
            why.add(c + " was loaded before it could be prepared");
            risky.put(own, why);
        }
        Object t = net.fabricmc.loader.impl.FabricLoaderImpl.INSTANCE.getGameProvider().getEntrypointTransformer();
        Field f = t.getClass().getDeclaredField("patchedClasses");
        f.setAccessible(true);
        Map<String, byte[]> old = (Map<String, byte[]>) f.get(t), all = new HashMap<>(old);
        for (Map.Entry<String, byte[]> e : classes.entrySet()) if (all.putIfAbsent(e.getKey(), e.getValue()) != null) throw new IllegalStateException(e.getKey() + " is already changed by the loader");
        f.set(t, all);
        // Ask the way the class loader and Mixin do. The loader may still change our version (access, client-only parts).
        for (String one : classes.keySet()) {
            byte[] b = l.getClassByteArray(one, true);
            if (b == null) continue;
            if (StateScan.modOf(b).equals("?")) { f.set(t, old); throw new IllegalStateException("the loader does not use it"); }
            break;
        }
        return new StateScan.Result(r.problems(), r.guarded(), risky, Map.of());
    }

    /** Reads the files of all mods that are on no list, in the background while the server runs. */
    public static synchronized void start() {
        if (reader != null) return;
        late = true;
        reader = CompletableFuture.supplyAsync(ModReading::read, r -> { Thread th = new Thread(r, "TechPerf mod reader"); th.setDaemon(true); th.setPriority(Thread.MIN_PRIORITY); th.start(); });
    }

    public static boolean done() { return reader != null && reader.isDone(); }
    /** Mods that would only need guards, but were not prepared at the start. */
    public static boolean needsRestart() {
        return late && done() && !reader.join().guarded().isEmpty() && reader.join().problems().values().stream().allMatch(Set::isEmpty);
    }

    private static StateScan.Result read() {
        Map<String, List<Path>> todo = new LinkedHashMap<>();
        Map<String, Set<String>> problems = new HashMap<>();
        for (ModContainer m : FabricLoader.getInstance().getAllMods()) if (!allowedByName(m)) {
            if (dataOnly(m)) problems.put(m.getMetadata().getId(), Set.of()); else todo.put(m.getMetadata().getId(), m.getRootPaths());
        }
        if (todo.isEmpty()) return new StateScan.Result(problems, Map.of(), Map.of(), Map.of());
        long t = System.nanoTime();
        String key = null;
        Path cache = FabricLoader.getInstance().getGameDir().resolve(".fabric").resolve("techperf-mods.cache");
        try {
            key = key(todo);
            StateScan.Result old = load(cache, key);
            if (old != null) {
                problems.putAll(old.problems());
                Verify.LOG.info("[techperf] dimension threading: {} other mods have not changed since they were read ({} ms)", todo.size(), (System.nanoTime() - t) / 1000000);
                return new StateScan.Result(problems, old.guarded(), old.risky(), old.classes());
            }
        } catch (Throwable e) { Verify.LOG.info("[techperf] dimension threading: reading the mods again: {}", e.toString()); }
        try {
            ModContainer mc = FabricLoader.getInstance().getModContainer("minecraft").orElse(null);
            StateScan.Result r = StateScan.scan(todo, FabricLoader.getInstance().getEnvironmentType() == EnvType.CLIENT, n -> {
                Path p = mc == null ? null : mc.findPath(n + ".class").orElse(null);
                try { return p == null ? null : Files.newInputStream(p); } catch (IOException e) { return null; }
            });
            if (key != null) try { save(cache, key, r); } catch (Throwable e) { Verify.LOG.info("[techperf] could not write {}: {}", cache, e.toString()); }
            problems.putAll(r.problems());
            Verify.LOG.info("[techperf] dimension threading: read {} other mods in {} ms", todo.size(), (System.nanoTime() - t) / 1000000);
            return new StateScan.Result(problems, r.guarded(), r.risky(), r.classes());
        } catch (Throwable e) {
            Verify.LOG.warn("[techperf] dimension threading: could not read the other mods' files", e);
            return new StateScan.Result(problems, Map.of(), Map.of(), Map.of());
        }
    }

    // ---- what was read, kept until a mod or the game changes

    /** Everything the result depends on: our version and every mod's file. */
    private static String key(Map<String, List<Path>> todo) throws IOException {
        StringBuilder b = new StringBuilder("1 ").append(FabricLoader.getInstance().getEnvironmentType()).append(' ').append(ALLOWED_BY_FLAG.stream().sorted().toList()).append('\n');
        List<String> l = new ArrayList<>();
        for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
            StringBuilder o = new StringBuilder(m.getMetadata().getId()).append(' ').append(m.getMetadata().getVersion().getFriendlyString()).append(' ').append(todo.containsKey(m.getMetadata().getId()));
            if (m.getOrigin().getKind() == net.fabricmc.loader.api.metadata.ModOrigin.Kind.PATH)
                for (Path p : m.getOrigin().getPaths()) if (Files.isRegularFile(p)) o.append(' ').append(Files.size(p)).append(' ').append(Files.getLastModifiedTime(p).toMillis());
            l.add(o.toString());
        }
        l.sort(null);
        return b.append(String.join("\n", l)).toString();
    }

    private static StateScan.Result load(Path f, String key) throws IOException {
        if (!Files.isRegularFile(f)) return null;
        try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(f)))) {
            if (!new String(in.readNBytes(in.readInt()), java.nio.charset.StandardCharsets.UTF_8).equals(key)) return null;
            Map<String, Set<String>> a = sets(in), b = sets(in), c = sets(in);
            Map<String, byte[]> d = new HashMap<>();
            for (int n = in.readInt(); n > 0; n--) { String k = in.readUTF(); d.put(k, in.readNBytes(in.readInt())); }
            if (in.readInt() != 0x7e54) return null;
            return new StateScan.Result(a, b, c, d);
        }
    }

    private static Map<String, Set<String>> sets(java.io.DataInputStream in) throws IOException {
        Map<String, Set<String>> m = new java.util.TreeMap<>();
        for (int n = in.readInt(); n > 0; n--) {
            Set<String> s = new java.util.TreeSet<>();
            m.put(in.readUTF(), s);
            for (int k = in.readInt(); k > 0; k--) s.add(in.readUTF());
        }
        return m;
    }

    private static void save(Path f, String key, StateScan.Result r) throws IOException {
        Files.createDirectories(f.getParent());
        Path tmp = f.resolveSibling("techperf-mods.tmp");
        try (java.io.DataOutputStream o = new java.io.DataOutputStream(new java.io.BufferedOutputStream(Files.newOutputStream(tmp)))) {
            byte[] k = key.getBytes(java.nio.charset.StandardCharsets.UTF_8);
            o.writeInt(k.length); o.write(k);
            for (Map<String, Set<String>> m : List.of(r.problems(), r.guarded(), r.risky())) {
                o.writeInt(m.size());
                for (Map.Entry<String, Set<String>> e : m.entrySet()) { o.writeUTF(e.getKey()); o.writeInt(e.getValue().size()); for (String s : e.getValue()) o.writeUTF(s); }
            }
            o.writeInt(r.classes().size());
            for (Map.Entry<String, byte[]> e : r.classes().entrySet()) { o.writeUTF(e.getKey()); o.writeInt(e.getValue().length); o.write(e.getValue()); }
            o.writeInt(0x7e54);
        }
        Files.move(tmp, f, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
    }

    /** Mods that may reach other dimensions while they tick: only for fast mode. */
    public static List<String> onlyFast() {
        List<String> l = new ArrayList<>(reader.join().risky().keySet());
        l.sort(null);
        return l;
    }

    /** Logs what was found and returns the mods dimension threads can't run with, fast mode or not. */
    public static List<String> verdict() {
        List<String> unknown = new ArrayList<>();
        StateScan.Result read = reader.join();
        for (ModContainer m : FabricLoader.getInstance().getAllMods()) {
            String id = m.getMetadata().getId();
            if (allowedByName(m)) {
                if (CLIENT_ONLY.contains(id)) Verify.LOG.info("[techperf] dimension threading: {} is client-only, allowed", id);
                else if (ALLOWED_BY_FLAG.contains(id)) Verify.LOG.info("[techperf] dimension threading: {} allowed by -Dtechperf.dimThreadsAllow", id);
                continue;
            }
            Set<String> why = read.problems().get(id), guarded = read.guarded().get(id);
            Set<String> risk = read.risky().get(id);
            if (risk != null) Verify.LOG.info("[techperf] dimension threading: {} may reach other dimensions, so it is only allowed in fast mode: {}{}", id,
                    String.join("; ", risk.stream().limit(3).toList()), risk.size() > 3 ? "; and " + (risk.size() - 3) + " more" : "");
            if (why != null && why.isEmpty() && guarded == null) { if (risk == null) Verify.LOG.info("[techperf] dimension threading: {} keeps nothing that dimensions share, allowed", id); continue; }
            if (why != null && why.isEmpty() && guardsIn) { Verify.LOG.info("[techperf] dimension threading: {} shares {} things between dimensions; they wait for their turn there, allowed", id, guarded.size()); continue; }
            if (why != null && !why.isEmpty()) Verify.LOG.info("[techperf] dimension threading: {} may share something between dimensions: {}{}", id,
                    String.join("; ", why.stream().limit(3).toList()), why.size() > 3 ? "; and " + (why.size() - 3) + " more" : "");
            // Guards are all or nothing: name the mods that prevent them, or, if none does, the ones that need them.
            if (why == null || !why.isEmpty() || !read.problems().values().stream().anyMatch(p -> !p.isEmpty())) unknown.add(id);
        }
        return unknown;
    }
}
