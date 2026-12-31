// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.compat;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import org.objectweb.asm.AnnotationVisitor;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.Type;

/**
 * Reads which methods of the game a mod changes with mixins, from the mod's files, without loading any of its classes.
 * Used before the game starts (see {@link ModCompat}).
 */
public final class MixinScan {
    private MixinScan() {}

    /** One change: {@code method} is a method name, or "*" when the mod picks methods with a pattern. */
    public record Hook(String mod, String mixin, String target, String method, Kind kind) {
        /** Whether this may change {@code cls.name}. */
        public boolean hits(String cls, String name) { return target.equals(cls) && (method.equals("*") || method.equals(name)); }
    }

    public enum Kind {
        /** The method is replaced, or a new one with this name is added. */
        REPLACE,
        /** Code is added to the method or a call in it is changed. */
        INJECT
    }

    /** Finds a file inside a mod, or returns null. */
    public interface Files2 { Path find(String name); }

    /** Every change by the mixins that apply on a server. Throws if a file can't be read: the caller must assume the worst. */
    public static List<Hook> scan(String mod, Files2 files, boolean client) throws IOException {
        List<Hook> out = new ArrayList<>();
        JsonObject meta = json(files.find("fabric.mod.json"));
        if (meta == null || !meta.has("mixins")) return out;
        for (JsonElement e : meta.getAsJsonArray("mixins")) {
            String cfg;
            if (e.isJsonObject()) {
                JsonObject o = e.getAsJsonObject();
                String env = o.has("environment") ? o.get("environment").getAsString() : "*";
                if (env.equals(client ? "server" : "client")) continue;
                cfg = o.get("config").getAsString();
            } else cfg = e.getAsString();
            JsonObject c = json(files.find(cfg));
            if (c == null) throw new IOException("no " + cfg);
            String pkg = c.has("package") ? c.get("package").getAsString() : "";
            for (String list : new String[] {"mixins", client ? "client" : "server"}) {
                if (!c.has(list)) continue;
                for (JsonElement m : c.getAsJsonArray(list)) {
                    String name = pkg.isEmpty() ? m.getAsString() : pkg + "." + m.getAsString();
                    Path p = files.find(name.replace('.', '/') + ".class");
                    if (p == null) continue;                  // listed but not shipped: it can't be applied either
                    try (InputStream in = Files.newInputStream(p)) { read(mod, name, in, out); }
                }
            }
        }
        return out;
    }

    private static JsonObject json(Path p) throws IOException {
        if (p == null) return null;
        try (Reader r = new InputStreamReader(Files.newInputStream(p), StandardCharsets.UTF_8)) {
            com.google.gson.stream.JsonReader j = new com.google.gson.stream.JsonReader(r);
            j.setLenient(true);
            return JsonParser.parseReader(j).getAsJsonObject();
        } catch (RuntimeException e) { throw new IOException(p + ": " + e); }
    }

    private static void read(String mod, String mixin, InputStream in, List<Hook> out) throws IOException {
        List<String> targets = new ArrayList<>();
        List<Object[]> methods = new ArrayList<>();           // {name, Kind}
        new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
            @Override public AnnotationVisitor visitAnnotation(String desc, boolean visible) {
                if (!desc.equals("Lorg/spongepowered/asm/mixin/Mixin;")) return null;
                return new AnnotationVisitor(Opcodes.ASM9) {
                    @Override public AnnotationVisitor visitArray(String n) {
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override public void visit(String k, Object v) {
                                targets.add((v instanceof Type t ? t.getClassName() : String.valueOf(v)).replace('/', '.'));
                            }
                        };
                    }
                };
            }

            @Override public MethodVisitor visitMethod(int access, String name, String desc, String sig, String[] ex) {
                if (name.startsWith("<") || (access & Opcodes.ACC_SYNTHETIC) != 0) return null;
                return new MethodVisitor(Opcodes.ASM9) {
                    private boolean own = (access & Opcodes.ACC_PRIVATE) == 0;   // a plain method becomes a method of the target
                    private final List<String> into = new ArrayList<>();
                    private boolean injector;

                    @Override public AnnotationVisitor visitAnnotation(String d, boolean visible) {
                        if (d.endsWith("/Overwrite;")) { own = true; return null; }
                        if (d.endsWith("/Shadow;") || d.endsWith("/Unique;") || d.endsWith("/Accessor;") || d.endsWith("/Invoker;") || d.endsWith("/Intrinsic;")) { own = false; return null; }
                        return new AnnotationVisitor(Opcodes.ASM9) {
                            @Override public void visit(String n, Object v) { if ("method".equals(n)) { injector = true; into.add(selector(String.valueOf(v))); } }
                            @Override public AnnotationVisitor visitArray(String n) {
                                if ("method".equals(n)) { injector = true; return new AnnotationVisitor(Opcodes.ASM9) {
                                    @Override public void visit(String k, Object v) { into.add(selector(String.valueOf(v))); }
                                }; }
                                if ("target".equals(n)) { injector = true; into.add("*"); }   // @Desc: rare, so not read
                                return null;
                            }
                        };
                    }

                    @Override public void visitEnd() {
                        if (injector) for (String m : into) methods.add(new Object[] {m, Kind.INJECT});
                        else if (own) methods.add(new Object[] {name, Kind.REPLACE});
                    }
                };
            }
        }, ClassReader.SKIP_CODE | ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
        for (String t : targets) for (Object[] m : methods) out.add(new Hook(mod, mixin, t, (String) m[0], (Kind) m[1]));
    }

    /** The method name in a mixin selector: "name", "name(I)V", "Lowner;name(I)V", "name*"; any other pattern is "*". */
    static String selector(String s) {
        s = s.trim();
        if (s.startsWith("/") || s.startsWith("@")) return "*";
        int p = s.indexOf('(');
        if (p >= 0) s = s.substring(0, p);
        int semi = s.lastIndexOf(';');
        if (semi >= 0) s = s.substring(semi + 1);
        int dot = s.lastIndexOf('.');
        if (dot >= 0) s = s.substring(dot + 1);
        int colon = s.indexOf(':');
        if (colon >= 0) s = s.substring(0, colon);
        int brace = s.indexOf('{');
        if (brace >= 0) s = s.substring(0, brace);
        while (s.length() > 1 && (s.endsWith("*") || s.endsWith("+"))) s = s.substring(0, s.length() - 1);   // "name*": every method called name
        if (s.startsWith("lambda$") && s.lastIndexOf('$') > 7) s = s.substring(7, s.lastIndexOf('$'));     // code inside that method
        return s.isEmpty() || s.contains("*") || s.contains("+") ? "*" : s;
    }
}
