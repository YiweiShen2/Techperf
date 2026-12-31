// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.shulker;

import dev.techperf.pathing.LevelPathCacheHolder;
import dev.techperf.pathing.SectionEpochs;
import dev.techperf.util.Verify;
import java.io.InputStream;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassVisitor;
import org.objectweb.asm.MethodVisitor;
import org.objectweb.asm.Opcodes;

/**
 * Remembers whether a box is free of block collisions. An entry is reused only while no block changed and no chunk
 * loaded or unloaded in the sections the vanilla scan covers, and only if every block there has a collision shape that
 * depends on nothing but its state and position (checked from the bytecode of getCollisionShape and getShape: they must
 * not read the level or the collision context). Anything else is computed the normal way.
 */
public final class BlockFreeCache {
    private static final class Key {
        final double a, b, c, d, e, f, ey; final boolean desc; final int h;
        Key(AABB x, double ey, boolean desc) {
            a = x.minX; b = x.minY; c = x.minZ; d = x.maxX; e = x.maxY; f = x.maxZ; this.ey = ey; this.desc = desc;
            long l = mix(Double.doubleToLongBits(a));
            l = mix(l ^ Double.doubleToLongBits(b)); l = mix(l ^ Double.doubleToLongBits(c));
            l = mix(l ^ Double.doubleToLongBits(d)); l = mix(l ^ Double.doubleToLongBits(e));
            l = mix(l ^ Double.doubleToLongBits(f)); l = mix(l ^ Double.doubleToLongBits(ey) ^ (desc ? 1 : 0));
            h = (int) (l ^ (l >>> 32));
        }
        private static long mix(long z) {
            z = (z ^ (z >>> 33)) * 0xff51afd7ed558ccdL;
            z = (z ^ (z >>> 33)) * 0xc4ceb9fe1a85ec53L;
            return z ^ (z >>> 33);
        }
        @Override public int hashCode() { return h; }
        @Override public boolean equals(Object o) {
            return o instanceof Key k && k.a == a && k.b == b && k.c == c && k.d == d && k.e == e && k.f == f && k.ey == ey && k.desc == desc;
        }
    }

    private static final byte FREE = 1, BLOCKED = 2, UNCACHEABLE = 3;
    private static final class Entry { long stamp; byte kind; }

    private final HashMap<Key, Entry> map = new HashMap<>();
    private static final boolean LITHIUM = FabricLoader.getInstance().isModLoaded("lithium");
    /** Off: -Dtechperf.noShulkerBlockCache=true. */
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noShulkerBlockCache");
    public static final boolean STATS = Boolean.getBoolean("techperf.shulkerStats");
    public static long hits, refused, misses;

    private static boolean compute(ServerLevel level, Entity entity, AABB box) {
        return LITHIUM ? dev.techperf.compat.LithiumBridge.noBlockCollision(level, entity, box)
                       : level.noBlockCollision(entity, box);
    }

    /** Only for shulkers: the scaffolding/fluid rule below relies on Shulker not overriding canStandOnFluid. */
    public static boolean noBlockCollision(ServerLevel level, Entity entity, AABB box) {
        if (!ENABLED) return compute(level, entity, box);
        BlockFreeCache self = ((Holder) level).techperf$blockFreeCache();
        SectionEpochs ep = ((LevelPathCacheHolder) level).techperf$pathCache().epochs;
        // Same block range as vanilla BlockCollisions (box widened by one block for oversized shapes).
        int x0 = Mth.floor(box.minX - 1.0E-7) - 1, x1 = Mth.floor(box.maxX + 1.0E-7) + 1;
        int y0 = Mth.floor(box.minY - 1.0E-7) - 1, y1 = Mth.floor(box.maxY + 1.0E-7) + 1;
        int z0 = Mth.floor(box.minZ - 1.0E-7) - 1, z1 = Mth.floor(box.maxZ + 1.0E-7) + 1;
        long stamp = 0;
        for (int sx = x0 >> 4; sx <= x1 >> 4; sx++)
            for (int sy = y0 >> 4; sy <= y1 >> 4; sy++)
                for (int sz = z0 >> 4; sz <= z1 >> 4; sz++)
                    stamp += ep.get(SectionPos.asLong(sx, sy, sz)) + 1;   // counters only grow, so any change moves the sum
        // The entity's Y and sneaking flag are part of the key because scaffolding and fluid shapes depend on them.
        double ey = entity.getY(); boolean desc = entity.isDescending();
        if (DIRECT) return self.direct(level, entity, box, ey, desc, stamp, x0, y0, z0, x1, y1, z1);
        Key key = new Key(box, ey, desc);
        Entry e = self.map.get(key);
        if (e != null && e.stamp == stamp) {
            if (e.kind == UNCACHEABLE) { if (STATS) refused++; return compute(level, entity, box); }
            if (STATS) hits++;
            boolean cached = e.kind == FREE;
            if (Verify.ON) {
                boolean real = level.noBlockCollision(entity, box);
                Verify.check("shulker.blockFree", real == cached, box);
                return real;
            }
            return cached;
        }
        if (STATS) misses++;
        boolean real = compute(level, entity, box);
        if (e == null) {
            if (self.map.size() > 131072) self.map.clear();
            e = new Entry();
            self.map.put(key, e);
        }
        e.stamp = stamp;
        e.kind = cacheable(level, x0, y0, z0, x1, y1, z1) ? (real ? FREE : BLOCKED) : UNCACHEABLE;
        return real;
    }

    // ---- direct-mapped table: no key objects, no chains; a colliding entry just replaces the old one ----
    public static final boolean DIRECT = Boolean.getBoolean("techperf.shulkerDirectCache");   // opt-in: no measurable gain
    private static final int BITS = 16, SIZE = 1 << BITS, MASK = SIZE - 1;
    private double[] dk;      // 7 doubles per slot: box min/max xyz, entity y
    private long[] dstamp;    // stamp; 0 = empty (real stamps are >= 1 since each section adds at least 1)
    private byte[] dkind;     // FREE/BLOCKED/UNCACHEABLE, | 8 when descending

    private boolean direct(ServerLevel level, Entity entity, AABB box, double ey, boolean desc, long stamp,
                           int x0, int y0, int z0, int x1, int y1, int z1) {
        if (dk == null) { dk = new double[SIZE * 7]; dstamp = new long[SIZE]; dkind = new byte[SIZE]; }
        long l = Key.mix(Double.doubleToLongBits(box.minX));
        l = Key.mix(l ^ Double.doubleToLongBits(box.minY)); l = Key.mix(l ^ Double.doubleToLongBits(box.minZ));
        l = Key.mix(l ^ Double.doubleToLongBits(box.maxX)); l = Key.mix(l ^ Double.doubleToLongBits(box.maxY));
        l = Key.mix(l ^ Double.doubleToLongBits(box.maxZ)); l = Key.mix(l ^ Double.doubleToLongBits(ey) ^ (desc ? 1 : 0));
        int slot = (int) (l ^ (l >>> 32)) & MASK, o = slot * 7;
        double[] k = dk; byte dflag = desc ? (byte) 8 : 0;
        boolean same = k[o] == box.minX && k[o + 1] == box.minY && k[o + 2] == box.minZ && k[o + 3] == box.maxX
                && k[o + 4] == box.maxY && k[o + 5] == box.maxZ && k[o + 6] == ey && (dkind[slot] & 8) == dflag;
        if (same && dstamp[slot] == stamp) {
            int kind = dkind[slot] & 7;
            if (kind == UNCACHEABLE) { if (STATS) refused++; return compute(level, entity, box); }
            if (STATS) hits++;
            boolean cached = kind == FREE;
            if (Verify.ON) {
                boolean real = level.noBlockCollision(entity, box);
                Verify.check("shulker.blockFree", real == cached, box);
                return real;
            }
            return cached;
        }
        if (STATS) misses++;
        boolean real = compute(level, entity, box);
        k[o] = box.minX; k[o + 1] = box.minY; k[o + 2] = box.minZ; k[o + 3] = box.maxX; k[o + 4] = box.maxY; k[o + 5] = box.maxZ; k[o + 6] = ey;
        dstamp[slot] = stamp;
        dkind[slot] = (byte) ((cacheable(level, x0, y0, z0, x1, y1, z1) ? (real ? FREE : BLOCKED) : UNCACHEABLE) | dflag);
        return real;
    }

    static boolean cacheable(ServerLevel level, int x0, int y0, int z0, int x1, int y1, int z1) {
        for (int cx = x0 >> 4; cx <= x1 >> 4; cx++)
            for (int cz = z0 >> 4; cz <= z1 >> 4; cz++)
                if (level.getChunkSource().getChunkNow(cx, cz) == null) return false;
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = x0; x <= x1; x++)
            for (int y = y0; y <= y1; y++)
                for (int z = z0; z <= z1; z++) {
                    BlockState s = level.getBlockState(p.set(x, y, z));
                    if (s.isAir()) continue;
                    Class<?> bc = s.getBlock().getClass();
                    // Scaffolding and fluids read only placement (false here), entity Y, sneaking, alwaysCollideWithFluid
                    // (false here) and canStandOnFluid (always false for a shulker). Y and sneaking are in the key.
                    if (bc == ScaffoldingBlock.class || bc == LiquidBlock.class) continue;
                    if (!pureShape(bc)) return false;
                }
        return true;
    }

    // ---- bytecode check: does any override of getCollisionShape / getShape read the level or the context? ----
    private static final Map<Class<?>, Boolean> PURE = new java.util.concurrent.ConcurrentHashMap<>();
    private static final String DESC_INT = "(Lnet/minecraft/class_2680;Lnet/minecraft/class_1922;Lnet/minecraft/class_2338;Lnet/minecraft/class_3726;)Lnet/minecraft/class_265;";
    private static final String COLLISION, SHAPE, DESC;
    static {
        COLLISION = "getCollisionShape";
        SHAPE = "getShape";
        DESC = "(Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/world/level/BlockGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/phys/shapes/CollisionContext;)Lnet/minecraft/world/phys/shapes/VoxelShape;";
    }

    static boolean pureShape(Class<?> cls) {
        Boolean b = PURE.get(cls);   // lock-free on the hot path; only a first look at a class takes the lock
        if (b != null) return b;
        return pureShapeSlow(cls);
    }

    private static synchronized boolean pureShapeSlow(Class<?> cls) {
        Boolean b = PURE.get(cls);
        if (b != null) return b;
        boolean pure = !dev.techperf.compat.ModCompat.shapeChanged(cls);
        for (Class<?> c = cls; c != null && c != BlockBehaviour.class && pure; c = c.getSuperclass()) pure = classPure(c);
        PURE.put(cls, pure);
        if (STATS && !pure) Verify.LOG.info("[techperf shulker] not cacheable: {}", cls.getName());
        return pure;
    }

    private static boolean classPure(Class<?> c) {
        String res = c.getName().replace('.', '/') + ".class";
        ClassLoader cl = c.getClassLoader() != null ? c.getClassLoader() : ClassLoader.getSystemClassLoader();
        try (InputStream in = cl.getResourceAsStream(res)) {
            if (in == null) return false;
            final boolean[] bad = {false};
            new ClassReader(in).accept(new ClassVisitor(Opcodes.ASM9) {
                @Override public MethodVisitor visitMethod(int acc, String name, String desc, String sig, String[] ex) {
                    if (!desc.equals(DESC) || !(name.equals(COLLISION) || name.equals(SHAPE))) return null;
                    return new MethodVisitor(Opcodes.ASM9) {
                        @Override public void visitVarInsn(int op, int var) {
                            if (op == Opcodes.ALOAD && (var == 2 || var == 4)) bad[0] = true;   // level or context
                        }
                    };
                }
            }, ClassReader.SKIP_DEBUG | ClassReader.SKIP_FRAMES);
            return !bad[0];
        } catch (Throwable t) {
            return false;
        }
    }

    public static String stats() { return "hits=" + hits + " refused=" + refused + " misses=" + misses; }

    public interface Holder {
        BlockFreeCache techperf$blockFreeCache();
    }
}
