// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.tnt;

import dev.techperf.util.Verify;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.objects.ObjectArrayList;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicInteger;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.MappingResolver;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityBasedExplosionDamageCalculator;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/**
 * Casts the 1352 explosion rays of one explosion (by default on the server thread, optionally on several threads) and
 * returns exactly what the original code would have returned, faster: each block's resistance is computed once per
 * explosion and chunks are looked up once.
 *
 * Why this is exact:
 * - The one random number per ray is drawn on the server thread first, in the original ray order.
 * - While the rays are cast, no block can change: the server thread waits, and the rays only read blocks.
 * - Each ray records the blocks it marks, in order. The records are then merged in ray order, so every set is filled
 *   in exactly the original order. HashSet / LongOpenHashSet iteration order depends only on what was inserted and in
 *   which order, so it comes out identical.
 * - Two kernels exist. With Lithium's block_raycast mixin active, its algorithm is reproduced (step length 0.3,
 *   air handling, LongOpenHashSet order, its explodedPositions count). Without Lithium, vanilla's is reproduced.
 *
 * The parallel path is used only when nothing else can differ:
 * - all chunks the rays can reach are loaded;
 * - the damage calculator is vanilla's (plain, or entity-based for an entity that does not override the two hooks);
 * - no Carpet rule that changes explosions is on;
 * - no unknown mixin modifies ServerExplosion.
 * Otherwise the original method runs unchanged.
 */
public final class ExplosionRays {
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noParallelTnt");
    // Measured on the 4-core test VM: one explosion in stone takes ~57 us single-threaded (Lithium: ~69 us), and splitting
    // its rays over 2-4 threads made it slower (75-400 us) because most of the work is the blocks next to the centre,
    // which every thread then has to read again. So the default is the faster single-threaded kernel; more threads
    // can be tried with -Dtechperf.tntThreads=N for explosions in open air, where rays are long.
    static final int THREADS = Math.max(1, Integer.getInteger("techperf.tntThreads", 1));
    public static final boolean STATS = Boolean.getBoolean("techperf.tntStats");
    public static final boolean TIME_ORIGINAL = Boolean.getBoolean("techperf.tntTimeOriginal");
    public static final boolean SERIAL = Boolean.getBoolean("techperf.tntSerial");
    public static final java.util.concurrent.atomic.AtomicLong origNanos = new java.util.concurrent.atomic.AtomicLong(), oursNanos = new java.util.concurrent.atomic.AtomicLong();
    public static final AtomicInteger parallelRuns = new AtomicInteger(), fallbacks = new AtomicInteger();


    // ---- ray directions, in the original loop order ----
    public static final int RAYS;
    static final double[] VX, VY, VZ;     // vanilla: normalised, times 0.30000001192092896 (0.3F widened)
    static final double[] LX, LY, LZ;     // Lithium: vec / dist * 0.3
    static {
        int n = 0;
        double[] vx = new double[1352], vy = new double[1352], vz = new double[1352];
        double[] lx = new double[1352], ly = new double[1352], lz = new double[1352];
        for (int i = 0; i < 16; i++)
            for (int j = 0; j < 16; j++)
                for (int k = 0; k < 16; k++) {
                    if (!(i == 0 || i == 15 || j == 0 || j == 15 || k == 0 || k == 15)) continue;
                    double x = i / 15.0F * 2.0F - 1.0F, y = j / 15.0F * 2.0F - 1.0F, z = k / 15.0F * 2.0F - 1.0F;
                    double len = Math.sqrt(x * x + y * y + z * z);
                    double nx = x / len, ny = y / len, nz = z / len;
                    vx[n] = nx * 0.30000001192092896; vy[n] = ny * 0.30000001192092896; vz[n] = nz * 0.30000001192092896;
                    lx[n] = x / len * 0.3; ly[n] = y / len * 0.3; lz[n] = z / len * 0.3;
                    n++;
                }
        RAYS = n; VX = vx; VY = vy; VZ = vz; LX = lx; LY = ly; LZ = lz;
    }

    // ---- Lithium's fields on ServerExplosion (from its block_raycast mixin) ----
    static final boolean LITHIUM_RAYCAST;
    private static final Field L_EXPLODED, L_AIR, L_STATES, L_RES;
    public static final boolean SAFE_MIXINS;
    /** Every mixin on ServerExplosion is a reviewed one, and none of them changes getSeenPercent's answer. */
    public static final boolean VIEW_SAFE;
    public static final java.util.List<String> UNKNOWN_MIXINS = new java.util.ArrayList<>();
    static {
        Field e = null, a = null, s = null, r = null;
        boolean lith = false, safe = true;
        java.util.Set<String> mixins = appliedMixins();
        for (String m : mixins) {
            if (m.startsWith("net.caffeinemc.mods.lithium.mixin.world.explosions.block_raycast.")) lith = true;
            if (!(m.startsWith("net.caffeinemc.mods.lithium.mixin.world.explosions.")
                    || m.startsWith("net.caffeinemc.mods.lithium.mixin.alloc.")
                    || m.startsWith("carpet.mixins.Explosion")
                    || m.startsWith("carpettisaddition.mixins.")
                    || m.startsWith("dev.techperf.")
                    // reviewed: these hook explode() at HEAD and hurtEntities(), not calculateExplodedPositions
                    || m.equals("carpetamsaddition.mixin.rule.itemAntiExplosion.ServerExplosionMixin")
                    || m.equals("club.mcams.carpet.mixin.rule.itemAntiExplosion.ExplosionImplMixin")
                    || m.equals("com.natamus.collective.fabric.mixin.ServerExplosionMixin")
                    || m.equals("com.serilum.collective.fabric.mixin.ServerExplosionMixin")
                    || !dev.techperf.compat.ModCompat.mayChange(m, "calculateExplodedPositions", "getSeenPercent"))) {
                safe = false;
                UNKNOWN_MIXINS.add(m);
                Verify.LOG.info("[techperf tnt] unknown mixin on ServerExplosion, parallel rays off: {}", m);
            }
        }
        if (mixins.isEmpty() && FabricLoader.getInstance().isModLoaded("lithium")) {
            safe = false;
            Verify.LOG.info("[techperf tnt] no mixin list for ServerExplosion, parallel rays off");
        }
        Verify.LOG.info("[techperf tnt] ServerExplosion mixins: {}", mixins);
        if (lith) {
            try {
                e = field("explodedPositions", LongOpenHashSet.class);
                a = field("explodeAirBlocks", boolean.class);
                s = field("cachedBlockStates", null);
                r = field("cachedResistances", null);
            } catch (Throwable t) {
                safe = false;
                Verify.LOG.info("[techperf tnt] Lithium explosion fields not found, parallel rays off: {}", t.toString());
            }
        }
        VIEW_SAFE = !mixins.isEmpty() && UNKNOWN_MIXINS.isEmpty();
        LITHIUM_RAYCAST = lith; L_EXPLODED = e; L_AIR = a; L_STATES = s; L_RES = r; SAFE_MIXINS = safe;
    }

    private static Field field(String name, Class<?> type) throws NoSuchFieldException {
        Field f = ServerExplosion.class.getDeclaredField(name);
        if (type != null && f.getType() != type) throw new NoSuchFieldException(name + " has type " + f.getType());
        f.setAccessible(true);
        return f;
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<String> appliedMixins() {
        java.util.Set<String> out = new java.util.HashSet<>();
        try {
            String target = "net.minecraft.world.level.ServerExplosion";
            Class<?> ci = Class.forName("org.spongepowered.asm.mixin.transformer.ClassInfo");
            Object info = ci.getMethod("forName", String.class).invoke(null, target.replace('.', '/'));
            java.util.Set<Object> set = new java.util.HashSet<>((java.util.Set<Object>) ci.getMethod("getAppliedMixins").invoke(info));
            Field mf = ci.getDeclaredField("mixins");   // mixins registered for this target, applied or not
            mf.setAccessible(true);
            set.addAll((java.util.Set<Object>) mf.get(info));
            for (Object m : set) out.add((String) Class.forName("org.spongepowered.asm.mixin.extensibility.IMixinInfo").getMethod("getClassName").invoke(m));
        } catch (Throwable t) {
            Verify.LOG.info("[techperf tnt] could not list ServerExplosion mixins: {}", t.toString());
        }
        return out;
    }

    // ---- Carpet rules that change explosions ----
    private static final Field C_OPT, C_NODMG, C_RANGE;
    static {
        Field o = null, n = null, r = null;
        try {
            Class<?> cs = Class.forName("carpet.CarpetSettings");
            o = cs.getField("optimizedTNT"); n = cs.getField("explosionNoBlockDamage"); r = cs.getField("tntRandomRange");
        } catch (Throwable ignored) {}
        C_OPT = o; C_NODMG = n; C_RANGE = r;
    }

    public static boolean carpetChangesExplosions() {
        try {
            if (C_OPT != null && C_OPT.getBoolean(null)) return true;
            if (C_NODMG != null && C_NODMG.getBoolean(null)) return true;
            if (C_RANGE != null && C_RANGE.getDouble(null) >= 0.0) return true;
            return false;
        } catch (Throwable t) {
            return true;
        }
    }

    // ---- damage calculator check ----
    private static final Map<Class<?>, Boolean> ENTITY_OK = new java.util.concurrent.ConcurrentHashMap<>();
    private static final String RES_NAME, EXPLODE_NAME;
    static {
        // 26.x runs with Mojang's own names (no obfuscation).
        RES_NAME = "getBlockExplosionResistance";
        EXPLODE_NAME = "shouldBlockExplode";
    }

    private static synchronized boolean entityHooksVanilla(Class<?> c) {
        Boolean b = ENTITY_OK.get(c);
        if (b != null) return b;
        boolean ok = true;
        for (Class<?> k = c; k != null && k != Entity.class && ok; k = k.getSuperclass())
            for (Method m : k.getDeclaredMethods())
                if ((m.getName().equals(RES_NAME) && m.getParameterCount() == 6)
                        || (m.getName().equals(EXPLODE_NAME) && m.getParameterCount() == 5)) { ok = false; break; }
        ENTITY_OK.put(c, ok);
        return ok;
    }

    private static boolean calculatorSafe(ExplosionDamageCalculator calc, Entity source) {
        if (calc.getClass() == ExplosionDamageCalculator.class) return true;
        return calc.getClass() == EntityBasedExplosionDamageCalculator.class && source != null && entityHooksVanilla(source.getClass());
    }

    // ---- the plan ----
    public static final class Plan {
        final ServerExplosion explosion; final ServerLevel level; final ExplosionDamageCalculator calc;
        final double cx, cy, cz; final float radius;
        final int chunkX0, chunkZ0, chunkW; final LevelChunk[] chunks;
        final int rx0, ry0, rz0, sy, sz, volume;       // cache region
        final float[] rand = new float[RAYS];
        final long[][] partEvents = new long[MAX_PARTS][]; final int[] partLen = new int[MAX_PARTS];
        final boolean lithium, explodeAir;
        final int minY, maxY;
        volatile Throwable failure;
        Plan(ServerExplosion e, ServerLevel l, ExplosionDamageCalculator c, Vec3 center, float r,
             int x0, int z0, int w, LevelChunk[] ch, boolean lith, boolean air, int rx0, int ry0, int rz0, int sx, int sy, int sz) {
            explosion = e; level = l; calc = c; cx = center.x; cy = center.y; cz = center.z; radius = r;
            chunkX0 = x0; chunkZ0 = z0; chunkW = w; chunks = ch; lithium = lith; explodeAir = air;
            minY = l.getMinY(); maxY = l.getMaxY();
            this.rx0 = rx0; this.ry0 = ry0; this.rz0 = rz0; this.sy = sy; this.sz = sz; this.volume = sx * sy * sz;
        }
        LevelChunk chunk(int bx, int bz) {
            return chunks[((bx >> 4) - chunkX0) * chunkW + ((bz >> 4) - chunkZ0)];
        }
        int cell(int x, int y, int z) {
            return ((x - rx0) * sy + (y - ry0)) * sz + (z - rz0);
        }
    }

    /** Returns null when the original code must run. Draws nothing from the random source. */
    static final java.util.concurrent.ConcurrentHashMap<String, AtomicInteger> WHY = new java.util.concurrent.ConcurrentHashMap<>();
    private static Plan no(String why) {
        if (STATS) WHY.computeIfAbsent(why, k -> new AtomicInteger()).incrementAndGet();
        return null;
    }

    public static Plan prepare(ServerExplosion e, ServerLevel level, ExplosionDamageCalculator calc, Entity source,
                               Vec3 center, float radius) {
        if (!ENABLED || !SAFE_MIXINS) return no("off");
        if (!(radius > 0.0F) || radius > 16.0F) return no("radius");
        if (carpetChangesExplosions()) return no("carpet");
        if (!calculatorSafe(calc, source)) return no("calculator");
        if (Math.abs(center.x) > 29_999_000 || Math.abs(center.z) > 29_999_000) return no("border");
        // Upper bound of how far a ray can travel: strength <= radius * 1.3 and every step costs at least 0.225.
        int steps = (int) Math.ceil(radius * 1.3F / 0.22500001F) + 2;
        double reach = steps * 0.30000002 + 2.0;
        int bx0 = Mth.floor(center.x - reach), bx1 = Mth.floor(center.x + reach);
        int by0 = Mth.floor(center.y - reach), by1 = Mth.floor(center.y + reach);
        int bz0 = Mth.floor(center.z - reach), bz1 = Mth.floor(center.z + reach);
        int x0 = bx0 >> 4, x1 = bx1 >> 4, z0 = bz0 >> 4, z1 = bz1 >> 4;
        int w = z1 - z0 + 1;
        LevelChunk[] ch = new LevelChunk[(x1 - x0 + 1) * w];
        for (int x = x0; x <= x1; x++)
            for (int z = z0; z <= z1; z++) {
                LevelChunk c = level.getChunkSource().getChunkNow(x, z);
                if (c == null) return no("unloaded");              // the original would load it; let it
                ch[(x - x0) * w + (z - z0)] = c;
            }
        boolean air = false;
        if (LITHIUM_RAYCAST) {
            try { air = L_AIR.getBoolean(e); } catch (Throwable t) { return no("lithiumField"); }
        }
        return new Plan(e, level, calc, center, radius, x0, z0, w, ch, LITHIUM_RAYCAST, air,
                bx0, by0, bz0, bx1 - bx0 + 1, by1 - by0 + 1, bz1 - bz0 + 1);
    }

    /** Draws the per-ray random numbers in the original order (server thread). */
    public static void drawRandom(Plan p, RandomSource random) {
        if (FAST_RANDOM && random.getClass() == net.minecraft.world.level.levelgen.LegacyRandomSource.class) {
            fastDraw(((dev.techperf.mixin.tnt.LegacyRandomAccess) random).techperf$seed(), p.rand);
            return;
        }
        for (int i = 0; i < RAYS; i++) p.rand[i] = random.nextFloat();
    }

    public static final boolean FAST_RANDOM = !Boolean.getBoolean("techperf.noTntFastRandom");

    /** LegacyRandomSource.nextFloat() RAYS times, with one read and one write of the seed instead of RAYS CAS. */
    public static void fastDraw(java.util.concurrent.atomic.AtomicLong seed, float[] out) {
        long s0 = seed.get(), s = s0;
        for (int i = 0; i < RAYS; i++) {
            s = s * 25214903917L + 11L & 281474976710655L;
            out[i] = (int) (s >> 24) * 5.9604645E-8F;
        }
        if (!seed.compareAndSet(s0, s)) throw new IllegalStateException("techperf: LegacyRandomSource used from two threads");
    }

    /** Verifier: the fast draw must give the same floats and the same final seed as RAYS nextFloat() calls. */
    public static void verifyFastDraw(RandomSource random) {
        if (!FAST_RANDOM || random.getClass() != net.minecraft.world.level.levelgen.LegacyRandomSource.class) return;
        long s = ((dev.techperf.mixin.tnt.LegacyRandomAccess) random).techperf$seed().get();
        java.util.concurrent.atomic.AtomicLong a = new java.util.concurrent.atomic.AtomicLong(s);
        float[] fast = new float[RAYS];
        fastDraw(a, fast);
        RandomSource copy = new net.minecraft.world.level.levelgen.LegacyRandomSource(s ^ 25214903917L);
        boolean same = true;
        for (int i = 0; i < RAYS; i++) same &= Float.floatToRawIntBits(copy.nextFloat()) == Float.floatToRawIntBits(fast[i]);
        same &= ((dev.techperf.mixin.tnt.LegacyRandomAccess) copy).techperf$seed().get() == a.get();
        dev.techperf.util.Verify.check("tnt.fastRandom", same, "seed=" + s);
    }

    // ---- workers ----
    static final int MAX_PARTS = 16;
    static final int PARTS = Math.min(MAX_PARTS, THREADS);
    private static final Worker[] WORKERS = new Worker[PARTS];
    private static volatile Plan job;
    private static volatile int generation;
    private static final AtomicInteger remaining = new AtomicInteger();
    private static final int SPIN = Integer.getInteger("techperf.tntSpin", 20000);
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    /** Per-thread cache of what each block costs a ray, valid for one explosion (stamped). */
    static final class Scratch {
        float[] res = new float[0]; BlockState[] state = new BlockState[0]; int[] stamp = new int[0];
        int gen;
        LongArrayList out = new LongArrayList(256);
        final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        void begin(int volume) {
            if (res.length < volume) {
                int n = Math.max(volume, res.length * 2);
                res = new float[n]; state = new BlockState[n]; stamp = new int[n]; gen = 0;
            }
            gen += 4;                         // low 2 bits: emitted-to-set-1 / emitted-to-set-2
            if (gen < 0 || gen == 0) { java.util.Arrays.fill(stamp, 0); gen = 4; }
            out.clear();
        }
    }

    static final class Worker extends Thread {
        final int part; volatile boolean parked; int seen;
        Worker(int part) { this.part = part; setName("techperf-tnt-" + part); setDaemon(true); }
        @Override public void run() {
            while (true) {
                int g = generation;
                for (int i = 0; i < SPIN && g == seen; i++) { Thread.onSpinWait(); g = generation; }
                if (g == seen) {
                    parked = true;
                    if (generation == seen) java.util.concurrent.locks.LockSupport.park(this);
                    parked = false;
                    continue;
                }
                seen = g;
                Plan p = job;
                try { castPart(p, part); } catch (Throwable t) { p.failure = t; }
                remaining.decrementAndGet();
            }
        }
    }

    static {
        for (int i = 1; i < PARTS; i++) { WORKERS[i] = new Worker(i); WORKERS[i].start(); }
    }

    /** Casts all rays in parallel and merges the results in ray order. Server thread only. */
    public static List<BlockPos> run(Plan p) {
        if (PARTS <= 1 || dev.techperf.dim.DimThreads.concurrentPhase) return runSerial(p);   // the ray workers serve one level at a time
        remaining.set(PARTS - 1);
        job = p;
        generation++;
        for (int i = 1; i < PARTS; i++) if (WORKERS[i].parked) java.util.concurrent.locks.LockSupport.unpark(WORKERS[i]);
        castPart(p, 0);
        while (remaining.get() != 0) Thread.onSpinWait();
        if (p.failure != null) throw new IllegalStateException("techperf explosion worker failed", p.failure);
        if (STATS) parallelRuns.incrementAndGet();
        return merge(p, PARTS);
    }

    /** All rays on the calling thread. */
    public static List<BlockPos> runSerial(Plan p) {
        if (STATS) parallelRuns.incrementAndGet();
        castRange(p, 0, 0, RAYS);
        return merge(p, 1);
    }

    private static void castPart(Plan p, int part) {
        castRange(p, part, RAYS * part / PARTS, RAYS * (part + 1) / PARTS);
    }

    private static void castRange(Plan p, int part, int from, int to) {
        Scratch s = SCRATCH.get();
        s.begin(p.volume);
        for (int r = from; r < to; r++) {
            if (p.lithium) castLithium(p, r, s); else castVanilla(p, r, s);
        }
        p.partEvents[part] = s.out.elements();     // owned by this thread until its next explosion
        p.partLen[part] = s.out.size();
    }

    // vanilla ServerExplosion.calculateExplodedPositions, one ray.
    // Each block's resistance is computed once per explosion (it depends only on the block state: the calculator is
    // vanilla's), and each block is emitted once per thread (adding it again to the set would change nothing).
    private static void castVanilla(Plan p, int r, Scratch s) {
        double dx = VX[r], dy = VY[r], dz = VZ[r];
        float strength = p.radius * (0.7F + p.rand[r] * 0.6F);
        double x = p.cx, y = p.cy, z = p.cz;
        BlockPos.MutableBlockPos pos = s.pos;
        int gen = s.gen;
        for (; strength > 0.0F; strength -= 0.22500001F) {
            int bx = Mth.floor(x), by = Mth.floor(y), bz = Mth.floor(z);
            if (by < p.minY || by > p.maxY) break;                 // isInWorldBounds (x/z are far from the border)
            int c = p.cell(bx, by, bz);
            int st = s.stamp[c];
            BlockState state;
            float total;
            if ((st & ~3) == gen) {
                total = s.res[c]; state = s.state[c];
            } else {
                pos.set(bx, by, bz);
                LevelChunk ch = p.chunk(bx, bz);
                state = ch.getBlockState(pos);
                FluidState fluid = ch.getFluidState(pos);
                Optional<Float> res = p.calc.getBlockExplosionResistance(p.explosion, p.level, pos, state, fluid);
                total = res.isPresent() ? (res.get() + 0.3F) * 0.3F : 0.0F;   // subtracting 0.0F changes nothing
                s.res[c] = total; s.state[c] = state; st = gen; s.stamp[c] = st;
            }
            strength -= total;
            if (strength > 0.0F && (st & 1) == 0) {
                pos.set(bx, by, bz);
                if (p.calc.shouldBlockExplode(p.explosion, p.level, pos, state, strength)) {
                    s.out.add(BlockPos.asLong(bx, by, bz));
                    s.stamp[c] = st | 1;
                }
            }
            x += dx; y += dy; z += dz;
        }
    }

    // Lithium's block_raycast performRayCast / traverseBlock / tryMarkBlockForDestruction, one ray.
    // Events are pairs: flags (1 = add to explodedPositions, 2 = add to the returned set), position.
    private static void castLithium(Plan p, int r, Scratch s) {
        double nx = LX[r], ny = LY[r], nz = LZ[r];
        float strength = p.radius * (0.7F + p.rand[r] * 0.6F);
        double sx = p.cx, sy = p.cy, sz = p.cz;
        int px = Integer.MIN_VALUE, py = Integer.MIN_VALUE, pz = Integer.MIN_VALUE;
        float prevRes = 0.0F;
        BlockState air = Blocks.AIR.defaultBlockState();
        FluidState empty = Fluids.EMPTY.defaultFluidState();
        BlockPos.MutableBlockPos pos = s.pos;
        int gen = s.gen;
        while (strength > 0.0F) {
            int bx = Mth.floor(sx), by = Mth.floor(sy), bz = Mth.floor(sz);
            float res;
            if (px == bx && py == by && pz == bz) {
                res = prevRes;
            } else {
                if (by < p.minY || by > p.maxY || bx < -30000000 || bz < -30000000 || bx >= 30000000 || bz >= 30000000) return;
                int c = p.cell(bx, by, bz);
                int st = s.stamp[c];
                BlockState state;
                float total;
                if ((st & ~3) == gen) {
                    total = s.res[c]; state = s.state[c];
                } else {
                    pos.set(bx, by, bz);
                    LevelChunk ch = p.chunk(bx, bz);
                    LevelChunkSection sec = ch.getSections()[ch.getSectionIndex(by)];
                    state = air;
                    Optional<Float> blast;
                    if (sec != null && !sec.hasOnlyAir()) {
                        state = sec.getBlockState(bx & 15, by & 15, bz & 15);
                        blast = state.getBlock() != Blocks.AIR
                                ? p.calc.getBlockExplosionResistance(p.explosion, p.level, pos, state, state.getFluidState())
                                : p.calc.getBlockExplosionResistance(p.explosion, p.level, pos, air, empty);
                    } else {
                        blast = p.calc.getBlockExplosionResistance(p.explosion, p.level, pos, air, empty);
                    }
                    total = blast.isPresent() ? (blast.get() + 0.3F) * 0.3F : 0.0F;
                    s.res[c] = total; s.state[c] = state; st = gen; s.stamp[c] = st;
                }
                float reduced = strength - total;
                if (reduced > 0.0F && (st & 3) != 3) {
                    int flags = 0;
                    if ((st & 1) == 0) { flags |= 1; st |= 1; }
                    if ((st & 2) == 0 && (p.explodeAir || !state.isAir())) {
                        pos.set(bx, by, bz);
                        if (p.calc.shouldBlockExplode(p.explosion, p.level, pos, state, reduced)) { flags |= 2; st |= 2; }
                    }
                    if (flags != 0) { s.out.add(flags); s.out.add(BlockPos.asLong(bx, by, bz)); s.stamp[c] = st; }
                }
                res = total;
                px = bx; py = by; pz = bz;
                prevRes = res;
            }
            strength -= res;
            strength -= 0.22500001F;
            sx += nx; sy += ny; sz += nz;
        }
    }

    private static List<BlockPos> merge(Plan p, int parts) {
        if (!p.lithium) {
            HashSet<BlockPos> set = new HashSet<>();
            for (int t = 0; t < parts; t++) {
                long[] ev = p.partEvents[t]; int n = p.partLen[t];
                for (int i = 0; i < n; i++) set.add(BlockPos.of(ev[i]));
            }
            return new ObjectArrayList<>(set);
        }
        LongOpenHashSet exploded;
        try { exploded = (LongOpenHashSet) L_EXPLODED.get(p.explosion); } catch (Throwable t) { throw new IllegalStateException(t); }
        LongOpenHashSet touched = new LongOpenHashSet(0);
        for (int t = 0; t < parts; t++) {
            long[] ev = p.partEvents[t]; int n = p.partLen[t];
            for (int i = 0; i < n; i += 2) {
                long flags = ev[i], pl = ev[i + 1];
                if ((flags & 1) != 0) exploded.add(pl);
                if ((flags & 2) != 0) touched.add(pl);
            }
        }
        List<BlockPos> list = new ObjectArrayList<>(new HashSet<BlockPos>(0));   // what Lithium's method body returns
        var it = touched.iterator();
        while (it.hasNext()) list.add(BlockPos.of(it.nextLong()));
        try { L_STATES.set(p.explosion, null); L_RES.set(p.explosion, null); } catch (Throwable ignored) {}
        return list;
    }

    // ---- verifier: compares against the original, using the random numbers the original drew ----
    public static final class Recorder {
        public static final ThreadLocal<Recorder> CURRENT = new ThreadLocal<>();
        public RandomSource target; public final int[] draws = new int[RAYS + 64]; public int n;
    }

    public static void verify(Plan p, List<BlockPos> original, Recorder rec, LongOpenHashSet originalExploded) {
        if (rec.n != RAYS) { Verify.check("tnt.rays.draws", false, "draws=" + rec.n); return; }
        for (int i = 0; i < RAYS; i++) p.rand[i] = rec.draws[i] * 5.9604645E-8F;
        LongOpenHashSet before = null;
        if (p.lithium) {
            // Recompute into a fresh explodedPositions so the original's set is left as it was
            try { before = (LongOpenHashSet) L_EXPLODED.get(p.explosion); L_EXPLODED.set(p.explosion, new LongOpenHashSet()); }
            catch (Throwable t) { return; }
        }
        List<BlockPos> mine = run(p);
        boolean same = mine.equals(original);
        if (p.lithium) {
            try {
                LongOpenHashSet ours = (LongOpenHashSet) L_EXPLODED.get(p.explosion);
                same &= sameOrder(ours, originalExploded);
                L_EXPLODED.set(p.explosion, before);
            } catch (Throwable t) { same = false; }
        }
        Verify.check("tnt.rays", same, "center=" + p.cx + "," + p.cy + "," + p.cz + " orig=" + original.size() + " mine=" + mine.size());
    }

    private static boolean sameOrder(LongOpenHashSet a, LongOpenHashSet b) {
        if (a.size() != b.size()) return false;
        var x = a.iterator(); var y = b.iterator();
        while (x.hasNext()) if (x.nextLong() != y.nextLong()) return false;
        return true;
    }

    public static LongOpenHashSet lithiumExploded(ServerExplosion e) {
        try { return L_EXPLODED == null ? null : (LongOpenHashSet) L_EXPLODED.get(e); } catch (Throwable t) { return null; }
    }

    public static String stats() { return "parallel=" + parallelRuns.get() + " fallback=" + fallbacks.get() + " " + WHY
                + " origUs/expl=" + (fallbacks.get() == 0 ? 0 : origNanos.get() / 1000 / fallbacks.get())
                + " oursUs/expl=" + (parallelRuns.get() == 0 ? 0 : oursNanos.get() / 1000 / Math.max(1, parallelRuns.get())); }
}
