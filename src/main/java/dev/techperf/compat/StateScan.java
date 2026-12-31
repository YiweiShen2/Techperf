// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.FileVisitResult;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.SimpleFileVisitor;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Handle;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InvokeDynamicInsnNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.TypeInsnNode;
import org.objectweb.asm.tree.analysis.Analyzer;
import org.objectweb.asm.tree.analysis.AnalyzerException;
import org.objectweb.asm.tree.analysis.Frame;
import org.objectweb.asm.tree.analysis.SourceInterpreter;
import org.objectweb.asm.tree.analysis.SourceValue;

/**
 * Decides from the class files of mods whether two dimensions may run their code at the same time (see DimThreads). A
 * mod passes only if none of its code can keep anything that is shared between dimensions while they tick: no static
 * or registered object that changes after start-up, no fields added to server-wide objects, no threads, no reflection,
 * no walking over all levels or all players. Everything vanilla that is shared is guarded by DimThreads itself. The
 * rules err on the side of saying no: a mod that fails only makes the dimensions tick one after another.
 *
 * Mods are read together, so that what one mod does with another mod's objects is seen. "Start-up" code is code that
 * is only reached from initializers, or from handlers that run outside the dimensions' ticks (server start, commands).
 *
 * A mod that only fails because of state its own code reaches is not refused: every method of the mods that touches that
 * state gets a call to {@link ModTurn} at its start, which makes a dimension wait for the earlier ones there, as it does
 * for the game's own shared state. That does not help where an earlier dimension's code may look at or change a later one
 * that is already running: walking over all levels or players, setting fields by reflection, writing to objects of the
 * game. Such a mod is "risky": it is refused, except in fast mode, which allows small differences from vanilla.
 *
 * No mod class is loaded; only the files are read.
 */
public final class StateScan {
    private final Map<String, Cls> classes = new HashMap<>();
    private final Map<String, Set<String>> problems = new TreeMap<>();
    /** Problems that waiting cures. */
    private final Map<String, Set<String>> curable = new TreeMap<>();
    private final Map<String, Set<String>> risky = new TreeMap<>();
    private final java.util.function.Function<String, InputStream> game;
    private final boolean client;
    private StateScan(boolean client, java.util.function.Function<String, InputStream> game) { this.client = client; this.game = game; }

    private static final class Cls {
        final String mod, name, parent;
        final List<String> interfaces;
        final boolean isInterface;
        final ClassNode node;
        Path file;
        boolean usesClient;
        final List<String> mixinTargets = new ArrayList<>();
        Cls(String mod, ClassNode n) {
            this.mod = mod; node = n; name = n.name; parent = n.superName; interfaces = n.interfaces;
            isInterface = (n.access & Opcodes.ACC_INTERFACE) != 0;
        }
        boolean mixin() { return !mixinTargets.isEmpty(); }
    }

    /**
     * @param problems for each mod the reasons why it can't be cleared; empty when it is safe, or safe with the guards
     * @param guarded  for each mod that needs guards, what they are for
     * @param risky    for each mod that may reach other dimensions, how
     * @param classes  the mods' classes with the guards added, by class name with dots; empty when a mod is refused
     */
    public record Result(Map<String, Set<String>> problems, Map<String, Set<String>> guarded, Map<String, Set<String>> risky, Map<String, byte[]> classes) {}

    /** {@code mods}: id to its files. {@code game}: finds a class file of the game, or returns null. */
    public static Result scan(Map<String, ? extends Collection<Path>> mods, boolean client, java.util.function.Function<String, InputStream> game) throws IOException {
        StateScan s = new StateScan(client, game);
        for (Map.Entry<String, ? extends Collection<Path>> e : mods.entrySet()) {
            s.problems.put(e.getKey(), new TreeSet<>());
            s.curable.put(e.getKey(), new TreeSet<>());
            s.risky.put(e.getKey(), new TreeSet<>());
            for (Path r : e.getValue()) s.load(e.getKey(), r);
        }
        s.check();
        Map<String, byte[]> out = new HashMap<>();
        s.curable.values().removeIf(Set::isEmpty);
        s.risky.values().removeIf(Set::isEmpty);
        if (!s.curable.isEmpty()) {
            s.guard();
            if (s.problems.values().stream().allMatch(Set::isEmpty)) out = s.write();
        }
        return new Result(s.problems, s.curable, s.risky, out);
    }

    private void load(String mod, Path root) throws IOException {
        Files.walkFileTree(root, new SimpleFileVisitor<>() {
            @Override public FileVisitResult visitFile(Path f, BasicFileAttributes a) throws IOException {
                String n = f.getFileName().toString();
                if (n.endsWith(".class") && !n.equals("module-info.class") && !n.equals("package-info.class") && !f.toString().contains("META-INF")) {
                    try (InputStream in = Files.newInputStream(f)) { read(mod, in, f); }
                }
                return FileVisitResult.CONTINUE;
            }
        });
    }

    private static boolean isClient(String t) {
        return t != null && (t.contains("net/minecraft/client/") || t.contains("com/mojang/blaze3d/") || t.contains("net/fabricmc/fabric/api/client/")
                || t.contains("net/fabricmc/api/ClientModInitializer"));
    }

    /** Code that shared-source mods (Serilum's) pack for the other loaders. */
    private static boolean otherLoader(String name) { 
        return name.contains("_common_forge/") || name.contains("_common_neoforge/") || (name.startsWith("com/serilum/") || name.startsWith("com/natamus/")) && (name.contains("/forge/") || name.contains("/neoforge/"));
    }

    private void read(String mod, InputStream in, Path file) throws IOException {
        ClassNode n = new ClassNode();
        new ClassReader(in).accept(n, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        if (otherLoader(n.name)) return;
        // The mod's part for another loader; Fabric never loads it.
        if (n.invisibleAnnotations != null || n.visibleAnnotations != null) for (List<AnnotationNode> l : java.util.Arrays.asList(n.invisibleAnnotations, n.visibleAnnotations))
            if (l != null) for (AnnotationNode a : l) if (a.desc.endsWith("forge/fml/common/Mod;") || a.desc.endsWith("neoforged/fml/common/Mod;")) return;
        Cls c = new Cls(mod, n);
        c.file = file;
        c.usesClient = isClient(c.parent) || c.interfaces.stream().anyMatch(StateScan::isClient);
        for (List<AnnotationNode> l : java.util.Arrays.asList(n.invisibleAnnotations, n.visibleAnnotations)) if (l != null) for (AnnotationNode a : l) {
            if (!a.desc.equals("Lorg/spongepowered/asm/mixin/Mixin;") || a.values == null) continue;
            for (int i = 0; i + 1 < a.values.size(); i += 2) {
                if (!(a.values.get(i).equals("value") || a.values.get(i).equals("targets")) || !(a.values.get(i + 1) instanceof List<?> ts)) continue;
                for (Object t : ts) c.mixinTargets.add((t instanceof Type y ? y.getInternalName() : String.valueOf(t)).replace('.', '/'));
            }
        }
        if (c.mixinTargets.stream().anyMatch(StateScan::isClient)) c.usesClient = true;
        for (MethodNode m : n.methods) for (AbstractInsnNode i : m.instructions) {
            if (i instanceof FieldInsnNode f && isClient(f.owner) || i instanceof MethodInsnNode k && isClient(k.owner) || i instanceof TypeInsnNode t && isClient(t.desc)) c.usesClient = true;
            else if (i instanceof InvokeDynamicInsnNode d) for (Object a : d.bsmArgs) if (a instanceof Handle h && isClient(h.getOwner())) c.usesClient = true;
        }
        classes.put(c.name, c);
    }

    // ---- which methods only run at start-up or outside the dimensions' ticks

    private final Set<String> runtime = new HashSet<>();
    private static final Set<String> ENTRY = Set.of("onInitialize", "onInitializeServer", "onInitializeClient", "onPreLaunch");

    private boolean onServer(Cls c) { return client || !c.usesClient; }

    /** Handlers of these types run outside the time when dimensions tick. */
    private static boolean outsideTick(String samType) {
        return samType.startsWith("net/fabricmc/fabric/api/event/lifecycle/v1/ServerLifecycleEvents") || samType.equals("net/fabricmc/fabric/api/command/v2/CommandRegistrationCallback")
                || samType.equals("com/mojang/brigadier/Command") || samType.equals("com/mojang/brigadier/suggestion/SuggestionProvider")
                || samType.startsWith("net/fabricmc/fabric/api/networking/v1/ServerPlayConnectionEvents") || samType.startsWith("net/fabricmc/fabric/api/networking/v1/ServerPlayNetworking");
    }

    /** Classes of the mods that directly extend or implement a type. */
    private final Map<String, List<Cls>> direct = new HashMap<>();

    private static String id(String owner, MethodNode m) { return owner + "." + m.name + m.desc; }
    private static boolean virtual(MethodNode m) { return (m.access & (Opcodes.ACC_STATIC | Opcodes.ACC_PRIVATE)) == 0 && !m.name.startsWith("<"); }

    /** Whether code outside the scanned mods may call this class's methods through a type of its own. */
    private boolean hasOutsideType(Cls c) {
        for (Cls k = c; k != null; k = classes.get(k.parent)) {
            if (classes.get(k.parent) == null && k.parent != null && !k.parent.equals("java/lang/Object") && !k.parent.equals("java/lang/Record") && !k.parent.equals("java/lang/Enum")) return true;
            for (String i : k.interfaces) { Cls o = classes.get(i); if (o == null || hasOutsideType(o)) return true; }
        }
        return false;
    }

    private void findRuntime() {
        Map<String, List<String>> byName = new HashMap<>();                 // virtual methods by name and descriptor
        Map<String, Boolean> all = new HashMap<>();                         // every method -> is an entry point
        Map<String, Set<String>> calls = new HashMap<>();
        Set<String> called = new HashSet<>();
        for (Cls c : classes.values()) if (onServer(c)) for (MethodNode m : c.node.methods) if (virtual(m)) byName.computeIfAbsent(m.name + m.desc, k -> new ArrayList<>()).add(id(c.name, m));
        Deque<String> todo = new ArrayDeque<>();
        for (Cls c : classes.values()) if (onServer(c)) {
            boolean plugin = c.interfaces.contains("org/spongepowered/asm/mixin/extensibility/IMixinConfigPlugin");
            boolean entryClass = c.interfaces.stream().anyMatch(i -> i.startsWith("net/fabricmc/api/") || i.startsWith("net/fabricmc/loader/api/entrypoint/"));
            boolean outside = hasOutsideType(c);
            for (MethodNode m : c.node.methods) {
                String me = id(c.name, m);
                boolean entry = m.name.equals("<clinit>") || plugin || entryClass && (ENTRY.contains(m.name) || m.name.equals("<init>"));
                all.put(me, entry);
                if (!entry && (c.mixin() || outside && virtual(m))) todo.add(me);
                Set<String> out = calls.computeIfAbsent(me, k -> new HashSet<>());
                for (AbstractInsnNode i : m.instructions) {
                    if (i instanceof MethodInsnNode k) targets(k.owner, k.name, k.desc, k.getOpcode(), byName, out);
                    else if (i instanceof InvokeDynamicInsnNode d) {
                        boolean out2 = outsideTick(Type.getReturnType(d.desc).getInternalName());
                        for (Object a : d.bsmArgs) if (a instanceof Handle h) {
                            Set<String> t = new HashSet<>();
                            targets(h.getOwner(), h.getName(), h.getDesc(), h.getTag() == Opcodes.H_INVOKESTATIC ? Opcodes.INVOKESTATIC : h.getTag() == Opcodes.H_INVOKESPECIAL || h.getTag() == Opcodes.H_NEWINVOKESPECIAL
                                    ? Opcodes.INVOKESPECIAL : Opcodes.INVOKEVIRTUAL, byName, t);
                            if (out2) called.addAll(t); else todo.addAll(t);
                        }
                    }
                }
                called.addAll(out);
            }
        }
        // Nobody in these mods calls it: another mod or the game may, at any time.
        for (Map.Entry<String, Boolean> e : all.entrySet()) if (!e.getValue() && !called.contains(e.getKey())) todo.add(e.getKey());
        while (!todo.isEmpty()) {
            String m = todo.pop();
            if (!all.containsKey(m) || m.contains(".<clinit>") || !runtime.add(m)) continue;
            todo.addAll(calls.getOrDefault(m, Set.of()));
        }
    }

    private void targets(String owner, String name, String desc, int op, Map<String, List<String>> byName, Set<String> out) {
        Cls c = classes.get(owner);
        if (op == Opcodes.INVOKESTATIC || op == Opcodes.INVOKESPECIAL) {
            for (; c != null; c = classes.get(c.parent)) for (MethodNode m : c.node.methods) if (m.name.equals(name) && m.desc.equals(desc)) { out.add(id(c.name, m)); return; }
            return;
        }
        if (c != null) for (MethodNode m : c.node.methods) if (m.name.equals(name) && m.desc.equals(desc) && !virtual(m)) { out.add(id(c.name, m)); return; }
        out.addAll(byName.getOrDefault(name + desc, List.of()));
    }

    // ---- what the code does with fields

    /** Fields ("class.name") written, or whose collection or array is changed, while dimensions tick; and why. */
    private final Map<String, String> changed = new HashMap<>();
    /** Kinds of value put in a field: a descriptor per captured object of a lambda, or "?" for anything else. */
    private final Map<String, Set<String>> puts = new HashMap<>();
    private final Map<String, Set<String>> captured = new TreeMap<>();

    private void problem(Cls c, String p) { problems.get(c.mod).add(p); }
    private void curable(Cls c, String p) { curable.get(c.mod).add(p); }
    private void risky(Cls c, String p) { risky.get(c.mod).add(p); }

    private static final Set<String> READS = Set.of("size", "isEmpty", "contains", "containsAll", "containsKey", "containsValue", "indexOf", "lastIndexOf", "iterator", "listIterator", "spliterator", "stream", "parallelStream", "forEach",
            "entrySet", "keySet", "values", "object2IntEntrySet", "toArray", "equals", "hashCode", "toString", "length", "first", "last", "firstKey", "lastKey", "firstEntry", "lastEntry", "floorEntry", "ceilingEntry", "floorKey",
            "ceilingKey", "lowerEntry", "higherEntry", "headMap", "tailMap", "subMap", "subList", "inverse", "asMap", "entries", "keys", "hasNext", "next", "getClass", "reversed", "cardinality", "nextSetBit", "test", "clone");
    /** Reads whose result can still be used to change the collection. */
    private static final Set<String> VIEWS = Set.of("iterator", "listIterator", "entrySet", "keySet", "values", "headMap", "tailMap", "subMap", "subList", "inverse", "asMap", "entries", "keys", "reversed", "object2IntEntrySet");
    private static boolean reads(String n) { return READS.contains(n) || n.startsWith("get") || n.startsWith("contains"); }

    /** Follows a value through variables, casts and views of a collection. */
    private static final class Flow extends SourceInterpreter {
        Flow() { super(Opcodes.ASM9); }
        @Override public SourceValue copyOperation(AbstractInsnNode i, SourceValue v) { return v; }
        @Override public SourceValue unaryOperation(AbstractInsnNode i, SourceValue v) { return i.getOpcode() == Opcodes.CHECKCAST ? v : super.unaryOperation(i, v); }
        @Override public SourceValue naryOperation(AbstractInsnNode i, List<? extends SourceValue> v) {
            return i instanceof MethodInsnNode m && m.getOpcode() != Opcodes.INVOKESTATIC && VIEWS.contains(m.name) ? v.get(0) : super.naryOperation(i, v);
        }
    }

    private void readMethod(Cls c, MethodNode m) {
        String where = c.name + "." + m.name;
        boolean rt = runtime.contains(id(c.name, m)), init = m.name.equals("<init>"), interesting = false, registers = false;
        for (AbstractInsnNode i : m.instructions) {
            if (i instanceof MethodInsnNode k) {
                if (rt) call(c, k.owner, k.name, where, m);
                if (k.name.equals("register") || k.name.equals("addPhaseOrdering")) registers = true;
            } else if (i instanceof InvokeDynamicInsnNode d) {
                if (rt) for (Object a : d.bsmArgs) if (a instanceof Handle h) call(c, h.getOwner(), h.getName(), where, m);
            } else if (i instanceof FieldInsnNode f) {
                boolean own = classes.containsKey(f.owner);
                if (own) interesting = true;
                if (rt && f.getOpcode() == Opcodes.PUTSTATIC) { changed.put(f.owner + "." + f.name, "changes"); if (!own) risky(c, "writes static " + f.owner + "." + f.name); }
                if (rt && f.getOpcode() == Opcodes.PUTFIELD && !(init && f.owner.equals(c.name))) {
                    changed.put(f.owner + "." + f.name, "changes");
                    if (f.owner.startsWith("net/minecraft/") && !perLevel(f.owner)) risky(c, "writes " + f.owner + "." + f.name);
                }
            }
        }
        if (registers) for (AbstractInsnNode i : m.instructions) if (i instanceof InvokeDynamicInsnNode d)
            for (Type t : Type.getArgumentTypes(d.desc)) captured.computeIfAbsent(c.mod, k -> new TreeSet<>()).add(t.getDescriptor() + " " + where);
        if (!interesting) return;
        Frame<SourceValue>[] frames;
        try { frames = new Analyzer<>(new Flow()).analyze(c.name, m); }
        catch (AnalyzerException | RuntimeException e) { problem(c, "can't follow " + where); return; }
        for (int n = 0; n < frames.length; n++) {
            Frame<SourceValue> f = frames[n];
            if (f == null) continue;
            AbstractInsnNode i = m.instructions.get(n);
            int op = i.getOpcode(), top = f.getStackSize() - 1;
            if (i instanceof MethodInsnNode k) {
                int args = Type.getArgumentTypes(k.desc).length, self = op == Opcodes.INVOKESTATIC ? 0 : 1;
                for (int a = 0; a < args + self; a++) for (FieldInsnNode g : fields(f.getStack(top - (args + self - 1) + a))) {
                    boolean mine = classes.containsKey(k.owner), lib = k.owner.startsWith("java/") || k.owner.startsWith("com/google/common/") || k.owner.startsWith("it/unimi/dsi/fastutil/") || k.owner.startsWith("com/google/gson/");
                    if (a == 0 && self == 1) { if (!reads(k.name) && !mine && rt) changed.put(key(g), "is changed in " + where); }
                    else if (mine || !lib || k.owner.equals("java/util/Collections") && !k.name.startsWith("max") && !k.name.startsWith("min")) { if (mine || rt) escape(g, where); }
                    else if (rt && k.name.equals("arraycopy") && a == 2 || rt && k.owner.equals("java/util/Arrays") && (k.name.equals("fill") || k.name.equals("sort"))) changed.put(key(g), "is changed in " + where);
                    else if (rt && k.owner.equals("java/util/Arrays") && k.name.equals("asList")) escape(g, where);
                }
            } else if (i instanceof InvokeDynamicInsnNode d) {
                int args = Type.getArgumentTypes(d.desc).length;
                for (int a = 0; a < args; a++) for (FieldInsnNode g : fields(f.getStack(top - a))) if (!d.name.equals("makeConcatWithConstants")) escape(g, where);
            } else if (op == Opcodes.ARETURN || op == Opcodes.AASTORE) {
                for (FieldInsnNode g : fields(f.getStack(top))) escape(g, where);
                if (op == Opcodes.AASTORE && rt) for (FieldInsnNode g : fields(f.getStack(top - 2))) changed.put(key(g), "is changed in " + where);
            } else if (op >= Opcodes.IASTORE && op <= Opcodes.SASTORE) {
                if (rt) for (FieldInsnNode g : fields(f.getStack(top - 2))) changed.put(key(g), "is changed in " + where);
            } else if (i instanceof FieldInsnNode g && (op == Opcodes.PUTSTATIC || op == Opcodes.PUTFIELD)) {
                SourceValue v = f.getStack(top);
                for (FieldInsnNode s : fields(v)) escape(s, where);
                if (!classes.containsKey(g.owner)) continue;
                Set<String> kinds = puts.computeIfAbsent(key(g), k -> new HashSet<>());
                for (AbstractInsnNode s : v.insns) {
                    if (s instanceof InvokeDynamicInsnNode d) for (Type t : Type.getArgumentTypes(d.desc)) kinds.add(t.getDescriptor());
                    else if (s instanceof MethodInsnNode k && k.getOpcode() == Opcodes.INVOKESTATIC && FIXED_OWNERS.contains(k.owner) && FIXED_CALLS.contains(k.name)) kinds.add("Ljava/lang/String;");
                    else kinds.add("?");
                }
                if (v.insns.isEmpty()) kinds.add("?");
            }
        }
    }

    private static String key(FieldInsnNode f) { return f.owner + "." + f.name; }

    /** The collection or array fields of these mods that a value may have come from. */
    private List<FieldInsnNode> fields(SourceValue v) {
        List<FieldInsnNode> l = new ArrayList<>(0);
        for (AbstractInsnNode i : v.insns) if (i instanceof FieldInsnNode f && (f.getOpcode() == Opcodes.GETSTATIC || f.getOpcode() == Opcodes.GETFIELD)
                && classes.containsKey(f.owner) && (f.desc.startsWith("[") || f.desc.startsWith("L") && collection(f.desc.substring(1, f.desc.length() - 1)))) l.add(f);
        return l;
    }
    private final Map<String, String> escaped = new HashMap<>();
    private void escape(FieldInsnNode g, String where) { escaped.putIfAbsent(key(g), "is handed on in " + where); }

    private static boolean collection(String t) {
        if (t.startsWith("java/util/concurrent/") || t.contains("Weak") || t.contains("Iterator")) return false;
        return (t.startsWith("java/util/") || t.startsWith("com/google/common/collect/") || t.startsWith("it/unimi/dsi/fastutil/"))
                && (t.endsWith("Map") || t.endsWith("Set") || t.endsWith("List") || t.equals("java/util/Collection"));
    }

    private static final Set<String> FIXED_OWNERS = Set.of("java/util/List", "java/util/Set", "java/util/Map", "com/google/common/collect/ImmutableList",
            "com/google/common/collect/ImmutableSet", "com/google/common/collect/ImmutableMap", "java/util/Collections");
    private static final Set<String> FIXED_CALLS = Set.of("of", "ofEntries", "copyOf", "emptyList", "emptyMap", "emptySet", "singletonList", "singleton", "singletonMap");

    private static final Set<String> PLAYER_READS = Set.of("getPlayerCount", "getMaxPlayers", "isOp", "isWhiteListed", "getViewDistance", "getSimulationDistance", "getServer");
    private void call(Cls c, String owner, String n, String where, MethodNode m) {
        if (owner.equals("net/minecraft/server/MinecraftServer") && (n.equals("getAllLevels") || n.equals("levelKeys"))
                || owner.equals("net/minecraft/server/players/PlayerList") && !PLAYER_READS.contains(n)) risky(c, "looks at all players or levels in " + where);
        else if (owner.startsWith("java/lang/reflect/") && (n.equals("set") || n.startsWith("setInt") || n.equals("newProxyInstance")) || owner.contains("Unsafe")) risky(c, "uses reflection in " + where);
        else if (owner.equals("java/lang/System") && (n.equals("load") || n.equals("loadLibrary"))) risky(c, "changes the JVM in " + where);
        // Its own threads run beside the game anyway; what it starts and when must keep its order.
        else if (owner.equals("java/lang/Thread") && !n.equals("currentThread") || owner.startsWith("java/util/concurrent/Execut") || owner.equals("java/util/concurrent/CompletableFuture")
                || owner.equals("java/util/concurrent/ForkJoinPool") || owner.equals("java/util/Timer")) { curable(c, "uses threads in " + where); guardAlso.add(id(c.name, m)); }
        else if (owner.startsWith("java/lang/reflect/") && n.equals("invoke") || owner.startsWith("java/lang/invoke/MethodHandle") || owner.startsWith("java/lang/invoke/VarHandle")
                || owner.equals("java/lang/System") && n.equals("setProperty")) { curable(c, "uses reflection in " + where); guardAlso.add(id(c.name, m)); }
    }
    private final Set<String> guardAlso = new HashSet<>();

    // ---- the verdict

    private void check() {
        // Classes that need the client can't load on a dedicated server.
        if (!client) {
            boolean more = true;
            while (more) {
                more = false;
                for (Cls c : classes.values()) if (!c.usesClient) {
                    Cls p = classes.get(c.parent);
                    int inner = c.name.lastIndexOf('$');
                    Cls o = inner > 0 ? classes.get(c.name.substring(0, inner)) : null;
                    if (p != null && p.usesClient || o != null && o.usesClient) { c.usesClient = true; more = true; }
                }
            }
        }
        for (Cls c : classes.values()) {
            if (c.parent != null) direct.computeIfAbsent(c.parent, k -> new ArrayList<>()).add(c);
            for (String i : c.interfaces) direct.computeIfAbsent(i, k -> new ArrayList<>()).add(c);
        }
        findRuntime();
        for (Cls c : classes.values()) if (onServer(c)) for (MethodNode m : c.node.methods) readMethod(c, m);
        for (Cls c : classes.values()) {
            if (!onServer(c)) continue;
            for (FieldNode f : c.node.fields) {
                if ((f.access & Opcodes.ACC_SYNTHETIC) != 0 && f.name.startsWith("$") || shadow(f)) continue;
                if ((f.access & Opcodes.ACC_STATIC) != 0) {
                    String why = field(c, f, new HashSet<>());
                    if (why != null) { curable(c, "static " + c.name + "." + f.name + " " + why); touchy.add(c.name + "." + f.name); }
                } else if (c.mixin()) {
                    for (String t : c.mixinTargets) if (!perLevel(t) && !t.endsWith("Accessor")) { curable(c, "adds field " + f.name + " to " + t); touchy.add(c.name + "." + f.name); }
                }
            }
            // An object of a game class of which there is one for all dimensions (a block, an item...), or a handler for the loader's events.
            String base = gameParent(c);
            if (c.mixin()) continue;
            if (base == null) for (String i : c.interfaces) if (i.startsWith("net/fabricmc/fabric/api/") || i.startsWith("net/minecraft/") && !perLevel(i)) base = i;
            if (base != null && !perLevel(base)) {
                String why = mutable(c, new HashSet<>());
                if (why != null) { curable(c, c.name + " (" + base + "): " + why); if (why.contains(" extends ")) wholeClasses.add(c.name); }
            }
        }
        for (Map.Entry<String, Set<String>> e : captured.entrySet()) for (String s : e.getValue()) {
            String why = value(s.substring(0, s.indexOf(' ')), new HashSet<>());
            if (why == null) continue;
            String where = s.substring(s.indexOf(' ') + 1);
            curable.get(e.getKey()).add("event handler keeps an object from " + where + ": " + why);
            wholeClasses.add(where.substring(0, where.lastIndexOf('.')));
        }
    }

    private static boolean shadow(FieldNode f) {
        for (List<AnnotationNode> l : java.util.Arrays.asList(f.visibleAnnotations, f.invisibleAnnotations)) if (l != null) for (AnnotationNode a : l) if (a.desc.endsWith("/Shadow;")) return true;
        return false;
    }

    /** Why what this field holds may change while dimensions tick; null when it can't. */
    private String field(Cls c, FieldNode f, Set<String> seen) {
        String key = c.name + "." + f.name, why = changed.get(key);
        if (why != null) return why;
        if (f.desc.length() == 1) return null;
        // Serilum's config comments: filled while the config is read, never looked at in a tick.
        if (f.name.equals("configMetaData") && (c.name.startsWith("com/serilum/") || c.name.startsWith("com/natamus/"))) return null;
        boolean array = f.desc.startsWith("[");
        if (array || collection(f.desc.substring(1, f.desc.length() - 1))) {
            if (!f.desc.contains("/Immutable")) {
                Set<String> p = puts.getOrDefault(key, Set.of("?"));
                if (!p.equals(Set.of("Ljava/lang/String;")) && (why = escaped.get(key)) != null) return why;
            }
            if (array) { String e = f.desc.substring(f.desc.lastIndexOf('[') + 1); return e.length() == 1 ? null : inside(value(e, seen)); }
            if (f.desc.startsWith("Lit/unimi") && f.signature == null) return null;
            if (f.signature == null) return "is a collection of unknown things";
            for (String t : f.signature.substring(f.signature.indexOf('<') < 0 ? f.signature.length() : f.signature.indexOf('<')).split("[<>;*+-]+"))
                if (t.startsWith("L") && (why = value(t + ";", seen)) != null) return inside(why);
            return null;
        }
        if ((why = value(f.desc, seen)) == null) return null;
        String t = f.desc.substring(1, f.desc.length() - 1);
        Set<String> p = puts.get(key);
        // Only ever holds lambdas: as safe as what they keep.
        if (!classes.containsKey(t) && !t.startsWith("net/minecraft/") && p != null && !p.contains("?") || p != null && classes.containsKey(t) && classes.get(t).isInterface && !p.contains("?")) {
            for (String k : p) { String w = value(k, seen); if (w != null) return "keeps " + w; }
            return null;
        }
        return "is " + why;
    }
    private static String inside(String why) { return why == null ? null : "holds " + why; }

    private static final Set<String> SAFE = Set.of("java/lang/String", "java/lang/Integer", "java/lang/Long", "java/lang/Double", "java/lang/Float", "java/lang/Boolean", "java/lang/Byte",
            "java/lang/Short", "java/lang/Character", "java/lang/Number", "java/lang/Class", "java/util/UUID", "java/util/regex/Pattern", "java/nio/file/Path", "java/math/BigDecimal", "java/math/BigInteger",
            "org/slf4j/Logger", "org/apache/logging/log4j/Logger", "org/slf4j/Marker", "org/apache/logging/log4j/Marker", "java/lang/reflect/Type", "com/mojang/brigadier/builder/LiteralArgumentBuilder", "java/util/Locale", "java/nio/charset/Charset", "java/time/Duration", "java/util/Comparator",
            "com/google/gson/Gson", "org/joml/Vector3fc", "net/fabricmc/loader/api/ModContainer", "net/fabricmc/loader/api/FabricLoader", "net/fabricmc/loader/api/Version",
            "net/fabricmc/fabric/api/event/Event", "net/fabricmc/fabric/api/attachment/v1/AttachmentType", "net/fabricmc/fabric/api/screenhandler/v1/ExtendedScreenHandlerType",
            "com/mojang/datafixers/util/Unit", "com/mojang/brigadier/exceptions/SimpleCommandExceptionType", "com/mojang/brigadier/exceptions/DynamicCommandExceptionType");
    /** Game types whose objects never change once made, or that the game itself shares between dimensions. */
    private static final Set<String> SAFE_GAME = Set.of("Identifier", "ResourceKey", "TagKey", "EntityDataAccessor", "EntityDataSerializer", "Holder", "Holder$Reference", "Component", "MutableComponent", "SoundEvent",
            "EntityType", "BlockEntityType", "GameRule", "GameRuleCategory", "VoxelShape", "BlockPos", "Vec3", "Vec3i", "AABB", "DataComponentType", "CustomPacketPayload$Type", "Type", "MobEffect", "SimpleParticleType", "ParticleType",
            "CreativeModeTab", "RecipeType", "RecipeSerializer", "Registry", "DefaultedRegistry", "Direction", "MapColor", "SoundType", "MenuType", "StreamCodec", "BlockState", "Style", "ChatFormatting", "ItemLike",
            "BlockSetType", "WoodType", "ToolMaterial", "ArmorMaterial", "FoodProperties", "Consumable", "Attribute", "AttributeModifier", "PoiType", "VillagerProfession", "StructureType", "StructurePieceType",
            "Feature", "FeatureType", "ConfiguredFeature", "PlacementModifierType", "LootItemFunctionType", "LootItemConditionType", "EntityDimensions", "Permission", "UniformInt", "ConstantInt", "BooleanProperty", "IntegerProperty", "EnumProperty", "Property", "ResourceLocation",
            "IntProvider", "MobCategory", "TrimPattern", "TrimMaterial", "PlayerTrigger", "MaterialRule", "Term", "InteractionResult", "Rarity", "ModelLayerLocation", "TextColor",
            // Fixed once the game has started, or only used while it starts.
            "EntityType$Builder", "BlockBehaviour$Properties", "BlockItemId", "BlockItemTagId", "SavedDataType", "ContextKey", "RecipeBookCategory", "ItemStackTemplate", "HolderSet", "HolderSet$Named", "SerializableArgument$Type",
            "Ingredient", "MemoryModuleType", "BlockFamily", "EnvironmentAttribute", "FileToIdConverter", "ConfigurationTask$Type", "Biome", "Climate$Parameter", "Rotations", "BootstrapContext", "RecipeOutput", "DensityFunction", "PermissionLevel", "PackType");
    /** Why an object of this type, reachable from every dimension, may change; null when it can't. */
    private String value(String desc, Set<String> seen) {
        if (desc.length() == 1) return null;
        if (desc.startsWith("[")) return "an array";
        String t = desc.substring(1, desc.length() - 1);
        if (t.startsWith("net/minecraft/") && fixed(t)) return null;
        if (SAFE.contains(t) || t.startsWith("com/mojang/serialization/")) return null;
        if (t.startsWith("com/google/common/collect/Immutable") && !t.endsWith("Builder")) return null;
        if (collection(t)) return "a collection that may change";
        if (t.startsWith("net/minecraft/")) {
            String s = t.substring(t.lastIndexOf('/') + 1);
            // World generation's building blocks: vanilla itself uses them from many threads at once.
            if (t.startsWith("net/minecraft/world/level/levelgen/") && !s.contains("Random") && !s.contains("Context") && !s.contains("NoiseChunk") && !s.contains("Beardifier") && !t.contains("templatesystem/StructureTemplate")) return null;
            if (SAFE_GAME.contains(s) || t.startsWith("net/minecraft/world/level/block/") && !t.contains("/entity/") && !t.contains("$") && !s.contains("Pos") && !s.contains("Finder")
                    || t.startsWith("net/minecraft/world/item/") && s.endsWith("Item")) return null;
            return "a " + t;
        }
        Cls own = classes.get(t);
        if (own == null) return Reviewed.TYPES.stream().anyMatch(t::startsWith) ? null : "a " + t;
        return mutable(own, seen);
    }

    private final Map<String, Boolean> fixedGame = new HashMap<>();
    /** An enum, a record or a final class of the game that only holds things that never change; read from its class file. */
    private boolean fixed(String t) {
        Boolean known = fixedGame.get(t);
        if (known != null) return known;
        fixedGame.put(t, false);                                         // while it is being looked at
        boolean ok = false;
        try (InputStream in = game.apply(t)) {
            if (in != null) {
                ClassNode n = new ClassNode();
                new ClassReader(in).accept(n, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
                if ("java/lang/Enum".equals(n.superName)) ok = true;
                else if ((n.access & Opcodes.ACC_FINAL) != 0 && ("java/lang/Object".equals(n.superName) || "java/lang/Record".equals(n.superName))) {
                    ok = true;
                    for (FieldNode f : n.fields) if ((f.access & Opcodes.ACC_STATIC) == 0
                            && ((f.access & Opcodes.ACC_FINAL) == 0 || f.desc.length() > 1 && value(f.desc, new HashSet<>()) != null)) { ok = false; break; }
                }
            }
        } catch (IOException | RuntimeException e) { ok = false; }
        fixedGame.put(t, ok);
        return ok;
    }

    // ---- the guards

    /** Fields ("class.name") whose use must wait for the dimension's turn. */
    private final Set<String> touchy = new HashSet<>();
    /** Classes with every method guarded. */
    private final Set<String> wholeClasses = new HashSet<>();
    private final Map<String, Set<String>> guards = new HashMap<>();       // class -> name and descriptor of its methods to guard

    private static boolean locks(MethodNode m) {
        for (AbstractInsnNode i : m.instructions)
            if (i.getOpcode() == Opcodes.MONITORENTER || i instanceof MethodInsnNode k && k.owner.startsWith("java/util/concurrent/locks/") && k.name.toLowerCase(java.util.Locale.ROOT).contains("lock")) return true;
        return false;
    }

    /** Finds the methods that touch shared state. A field of an object the mods may share counts when it can change; what belongs to one entity, block entity or level does not. */
    private void guard() {
        for (Cls c : classes.values()) {
            if (!onServer(c) || c.mixin()) continue;
            String base = gameParent(c);
            if (base != null && perLevel(base)) continue;
            for (FieldNode f : c.node.fields) if ((f.access & Opcodes.ACC_STATIC) == 0 && field(c, f, new HashSet<>()) != null) touchy.add(c.name + "." + f.name);
        }
        for (Cls c : classes.values()) {
            if (!onServer(c)) continue;
            for (MethodNode m : c.node.methods) {
                if (m.name.equals("<clinit>") || (m.access & (Opcodes.ACC_ABSTRACT | Opcodes.ACC_NATIVE)) != 0 || !runtime.contains(id(c.name, m))) continue;
                // Nobody may wait while holding a lock an earlier dimension could want, so wait before taking it.
                boolean sync = (m.access & Opcodes.ACC_SYNCHRONIZED) != 0;
                boolean g = sync || wholeClasses.contains(c.name) || guardAlso.contains(id(c.name, m)) || locks(m);
                if (!g) for (AbstractInsnNode i : m.instructions) if (i instanceof FieldInsnNode f && touches(f)) { g = true; break; }
                if (g) guards.computeIfAbsent(c.name, k -> new HashSet<>()).add(m.name + m.desc);
            }
        }
    }

    /** The field an instruction names may be declared by a parent of the class it names. */
    private boolean touches(FieldInsnNode f) {
        for (Cls c = classes.get(f.owner); c != null; c = classes.get(c.parent)) {
            if (touchy.contains(c.name + "." + f.name)) return true;
            for (String i : c.interfaces) if (touchy.contains(i + "." + f.name)) return true;
        }
        return false;
    }

    /** The class with a guard in every method that has code, constructors and class setup excepted. */
    static byte[] guardAll(InputStream in, String mod) throws IOException {
        ClassReader r = new ClassReader(in);
        org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(r, 0);
        r.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, w) {
            @Override public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                org.objectweb.asm.MethodVisitor v = super.visitMethod(access, name, desc, sig, ex);
                return name.startsWith("<") ? v : waiting(v, mod);
            }
        }, 0);
        return w.toByteArray();
    }

    private static final String SHARED = "/collective_common_fabric/";
    /** The class with a wait right before each use of one of Collective's shared tables, or null if it uses none. */
    static byte[] guardCollective(byte[] cls, String mod) {
        boolean[] any = {false};
        ClassReader r = new ClassReader(cls);
        if (r.getClassName().endsWith(SHARED + PLACED) && onlyPerKey(r)) return lockedMaps(r);
        org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(r, 0);
        r.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, w) {
            @Override public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                org.objectweb.asm.MethodVisitor v = super.visitMethod(access, name, desc, sig, ex);
                return name.equals("<clinit>") ? v : new org.objectweb.asm.MethodVisitor(Opcodes.ASM9, v) {
                    boolean here;
                    @Override public void visitFieldInsn(int op, String owner, String field, String d) {
                        int at = owner.indexOf(SHARED);
                        if ((op == Opcodes.GETSTATIC || op == Opcodes.PUTSTATIC) && at > 0 && Reviewed.COLLECTIVE_FIELDS.contains(owner.substring(at + SHARED.length()) + "." + field)) {
                            here = any[0] = true;
                            super.visitLdcInsn(mod);
                            super.visitMethodInsn(Opcodes.INVOKESTATIC, "dev/techperf/dim/ModTurn", "take", "(Ljava/lang/String;)V", false);
                        }
                        super.visitFieldInsn(op, owner, field, d);
                    }
                    @Override public void visitMaxs(int stack, int locals) { super.visitMaxs(here ? stack + 1 : stack, locals); }
                };
            }
        }, 0);
        return any[0] ? w.toByteArray() : null;
    }

    /**
     * Collective's placed-block tracking. Its two weak maps have one entry per level and it only ever asks for the entry of
     * the level that is ticking, so maps that lock themselves are enough. It asks every tick, even with nothing to track,
     * so a wait here would keep the levels in order all the time.
     */
    private static final String PLACED = "features/PlayerPlacedBlocksFeature", WEAK = "java/util/WeakHashMap", LOCKED_MAP = "dev/techperf/dim/ModGuards$SyncWeakHashMap";
    private static final Set<String> PER_KEY = Set.of("<init>", "get", "put", "remove", "containsKey", "computeIfAbsent");

    private static boolean onlyPerKey(ClassReader r) {
        boolean[] ok = {true};
        r.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            @Override public org.objectweb.asm.MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                return new org.objectweb.asm.MethodVisitor(Opcodes.ASM9) {
                    @Override public void visitTypeInsn(int op, String type) { if (type.equals(WEAK) && !n.equals("<clinit>")) ok[0] = false; }
                    @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) { if (owner.equals(WEAK) && !PER_KEY.contains(name)) ok[0] = false; }
                    @Override public void visitFieldInsn(int op, String owner, String f, String t) {
                        // Seen as anything but a WeakHashMap, or stored again after start-up, the map could be used in other ways.
                        if (Reviewed.COLLECTIVE_FIELDS.contains(PLACED + "." + f) && (!t.equals("L" + WEAK + ";") || op == Opcodes.PUTSTATIC && !n.equals("<clinit>"))) ok[0] = false;
                    }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return ok[0];
    }

    private static byte[] lockedMaps(ClassReader r) {
        org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(r, 0);
        r.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, w) {
            @Override public org.objectweb.asm.MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                org.objectweb.asm.MethodVisitor v = super.visitMethod(a, n, d, s, e);
                return !n.equals("<clinit>") ? v : new org.objectweb.asm.MethodVisitor(Opcodes.ASM9, v) {
                    @Override public void visitTypeInsn(int op, String type) { super.visitTypeInsn(op, op == Opcodes.NEW && type.equals(WEAK) ? LOCKED_MAP : type); }
                    @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) { super.visitMethodInsn(op, name.equals("<init>") && owner.equals(WEAK) ? LOCKED_MAP : owner, name, desc, itf); }
                };
            }
        }, 0);
        return w.toByteArray();
    }

    private static org.objectweb.asm.MethodVisitor waiting(org.objectweb.asm.MethodVisitor v, String mod) {
        return new org.objectweb.asm.MethodVisitor(Opcodes.ASM9, v) {
            @Override public void visitCode() {
                super.visitCode();
                super.visitLdcInsn(mod);
                super.visitMethodInsn(Opcodes.INVOKESTATIC, "dev/techperf/dim/ModTurn", "take", "(Ljava/lang/String;)V", false);
            }
            @Override public void visitMaxs(int stack, int locals) { super.visitMaxs(Math.max(stack, 1), locals); }
        };
    }

    /** The mod named in the guards of a class made by {@link #write}. */
    static String modOf(byte[] cls) {
        String[] mod = {"?"};
        new ClassReader(cls).accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9) {
            @Override public org.objectweb.asm.MethodVisitor visitMethod(int a, String n, String d, String s, String[] e) {
                return new org.objectweb.asm.MethodVisitor(Opcodes.ASM9) {
                    String last;
                    @Override public void visitLdcInsn(Object o) { last = o instanceof String t ? t : null; }
                    @Override public void visitMethodInsn(int op, String owner, String name, String desc, boolean itf) { if (owner.equals("dev/techperf/dim/ModTurn")) mod[0] = last; if (owner.equals(LOCKED_MAP) && mod[0].equals("?")) mod[0] = "collective"; }
                };
            }
        }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        return mod[0];
    }

    private Map<String, byte[]> write() throws IOException {
        Map<String, byte[]> out = new HashMap<>();
        for (Map.Entry<String, Set<String>> e : guards.entrySet()) {
            Cls c = classes.get(e.getKey());
            ClassReader r;
            try (InputStream in = Files.newInputStream(c.file)) { r = new ClassReader(in); }
            org.objectweb.asm.ClassWriter w = new org.objectweb.asm.ClassWriter(r, 0);
            r.accept(new org.objectweb.asm.ClassVisitor(Opcodes.ASM9, w) {
                @Override public org.objectweb.asm.MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                    if (!e.getValue().contains(name + desc)) return super.visitMethod(access, name, desc, sig, ex);
                    if ((access & Opcodes.ACC_SYNCHRONIZED) != 0) {
                        // name() waits, then calls the original, which takes the lock under another name.
                        boolean st = (access & Opcodes.ACC_STATIC) != 0;
                        String inner = "techperf$locked$" + name;
                        org.objectweb.asm.MethodVisitor o = super.visitMethod(access & ~(Opcodes.ACC_SYNCHRONIZED | Opcodes.ACC_VARARGS), name, desc, sig, ex);
                        Runnable outer = () -> {
                        o.visitCode();
                        o.visitLdcInsn(c.mod);
                        o.visitMethodInsn(Opcodes.INVOKESTATIC, "dev/techperf/dim/ModTurn", "take", "(Ljava/lang/String;)V", false);
                        int at = 0;
                        if (!st) o.visitVarInsn(Opcodes.ALOAD, at++);
                        for (Type t : Type.getArgumentTypes(desc)) { o.visitVarInsn(t.getOpcode(Opcodes.ILOAD), at); at += t.getSize(); }
                        o.visitMethodInsn(st ? Opcodes.INVOKESTATIC : Opcodes.INVOKESPECIAL, c.name, inner, desc, false);
                        o.visitInsn(Type.getReturnType(desc).getOpcode(Opcodes.IRETURN));
                        o.visitMaxs(Math.max(at, 2), at);
                        o.visitEnd();
                        };
                        org.objectweb.asm.MethodVisitor in = super.visitMethod(access & ~(Opcodes.ACC_PUBLIC | Opcodes.ACC_PROTECTED | Opcodes.ACC_FINAL | Opcodes.ACC_BRIDGE) | Opcodes.ACC_PRIVATE | Opcodes.ACC_SYNTHETIC, inner, desc, null, ex);
                        if (!c.mixin()) { outer.run(); return in; }
                        return new org.objectweb.asm.MethodVisitor(Opcodes.ASM9, in) {
                            @Override public org.objectweb.asm.AnnotationVisitor visitAnnotation(String d, boolean v) { return o.visitAnnotation(d, v); }
                            @Override public void visitAnnotableParameterCount(int n, boolean v) { o.visitAnnotableParameterCount(n, v); }
                            @Override public org.objectweb.asm.AnnotationVisitor visitParameterAnnotation(int n, String d, boolean v) { return o.visitParameterAnnotation(n, d, v); }
                            @Override public void visitCode() { outer.run(); super.visitCode(); }
                        };
                    }
                    org.objectweb.asm.MethodVisitor v = super.visitMethod(access, name, desc, sig, ex);
                    return waiting(v, c.mod);
                }
            }, 0);
            out.put(c.name.replace('/', '.'), w.toByteArray());
        }
        return out;
    }

    /** Parents from outside the game and these mods that keep nothing that changes. */
    private static final Set<String> STATELESS = Set.of("kotlin/jvm/internal/Lambda", "java/lang/Number", "com/google/gson/TypeAdapter", "com/google/gson/reflect/TypeToken", "java/util/AbstractMap", "java/util/AbstractList", "java/util/AbstractSet", "java/util/AbstractCollection");

    /** Why objects of this class of the mod, or of a class extending it, can change; null when they can't. */
    private String mutable(Cls c, Set<String> seen) {
        if (!seen.add(c.name)) return null;
        Deque<Cls> todo = new ArrayDeque<>(List.of(c));
        Set<Cls> below = new java.util.LinkedHashSet<>();
        for (Deque<String> q = new ArrayDeque<>(List.of(c.name)); !q.isEmpty(); ) for (Cls k : direct.getOrDefault(q.pop(), List.of())) if (below.add(k)) q.add(k.name);
        for (Cls k : below) if (k != c && onServer(k)) todo.add(k);
        for (Cls p = classes.get(c.parent); p != null; p = classes.get(p.parent)) todo.add(p);
        for (Cls k : todo) for (FieldNode f : k.node.fields) {
            if ((f.access & Opcodes.ACC_STATIC) != 0) continue;
            String why = field(k, f, seen);
            if (why != null) return k.name + "." + f.name + " " + why;
        }
        if (c.isInterface || gameParent(c) != null) return null;           // the game's own part of it is the game's business
        for (Cls k : todo) if (k.parent != null && !k.parent.equals("java/lang/Object") && !k.parent.equals("java/lang/Record") && !k.parent.equals("java/lang/Enum") && classes.get(k.parent) == null)
{ if (!STATELESS.contains(k.parent)) { wholeClasses.add(k.name); return k.name + " extends " + k.parent; } }
        return null;
    }

    /** The first game class this class extends, or null. */
    private String gameParent(Cls c) {
        String p = c.parent;
        for (int i = 0; i < 50 && p != null; i++) {
            if (p.startsWith("net/minecraft/")) return p;
            Cls k = classes.get(p);
            if (k == null) return null;
            p = k.parent;
        }
        return null;
    }

    /** Game classes whose objects belong to one dimension at a time. */
    private static boolean perLevel(String t) {
        String s = t.substring(t.lastIndexOf('/') + 1);
        if (t.startsWith("net/minecraft/world/entity/")) return !s.contains("Type") && !t.startsWith("net/minecraft/world/entity/ai/attributes/Attribute") && !s.contains("Trades") && !s.contains("Sensing")
                && !s.equals("MobCategory") && !s.contains("Profession") && !s.contains("Factory") && !t.contains("/raid/") && !t.contains("/schedule/") && !t.contains("/behavior/");
        return t.startsWith("net/minecraft/world/level/block/entity/") && !s.contains("Type") || t.startsWith("net/minecraft/world/inventory/") && !s.contains("Type")
                || t.equals("net/minecraft/server/level/ServerLevel") || t.equals("net/minecraft/world/level/Level") || t.equals("net/minecraft/world/level/chunk/LevelChunk")
                || t.equals("net/minecraft/server/level/ServerPlayer") || t.equals("net/minecraft/world/level/ServerExplosion")
                || t.startsWith("net/minecraft/network/protocol/") || t.startsWith("net/minecraft/client/");
    }
}
