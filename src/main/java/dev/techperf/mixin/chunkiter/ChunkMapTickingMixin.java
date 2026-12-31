// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.chunkiter;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.chunkiter.TickingChunks;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.function.Consumer;
import net.minecraft.server.level.ChunkHolder;
import net.minecraft.server.level.ChunkMap;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkMap.class)
public abstract class ChunkMapTickingMixin {
    @Shadow public abstract net.minecraft.server.level.DistanceManager getDistanceManager();
    @Shadow protected abstract ChunkHolder getVisibleChunkIfPresent(long pos);
    @Unique private int techperf$mapMods;
    @Unique private int techperf$dbg;
    @Unique private LevelChunk[] techperf$chunks;
    @Unique private ChunkHolder[] techperf$pending = new ChunkHolder[0];
    @Unique private int techperf$trackerMods = -1, techperf$holderMods = -1, techperf$builtMapMods = -1;

    @Inject(method = "promoteChunkMap", at = @At(value = "FIELD", opcode = org.objectweb.asm.Opcodes.PUTFIELD, target = "Lnet/minecraft/server/level/ChunkMap;visibleChunkMap:Lit/unimi/dsi/fastutil/longs/Long2ObjectLinkedOpenHashMap;"))
    private void techperf$promote(CallbackInfoReturnable<Boolean> cir) { techperf$mapMods++; }

    @WrapMethod(method = "forEachBlockTickingChunk")
    private void techperf$cachedTicking(Consumer<LevelChunk> action, Operation<Void> original) {
        if (!TickingChunks.ENABLED) { original.call(action); return; }
        int tm = ((TickingChunks.Tracker) ((DistanceManagerAccessor) this.getDistanceManager()).techperf$tracker()).techperf$mods();
        int hm = TickingChunks.HOLDER_FUTURES.get();
        boolean valid = techperf$chunks != null && tm == techperf$trackerMods && hm == techperf$holderMods && techperf$mapMods == techperf$builtMapMods;
        if (valid) for (ChunkHolder h : techperf$pending) if (h.getTickingChunk() != null) { valid = false; break; }
        if (!valid) {
            if (Verify.ON) { techperf$dbg++; if (techperf$dbg % 50 == 0) Verify.LOG.info("[techperf chunks] rebuild {} null={} tracker={} holder={} map={}", techperf$dbg, techperf$chunks == null, tm != techperf$trackerMods, hm != techperf$holderMods, techperf$mapMods != techperf$builtMapMods); }
            ArrayList<LevelChunk> list = new ArrayList<>();
            ArrayList<ChunkHolder> pending = new ArrayList<>();
                        this.getDistanceManager().forEachEntityTickingChunk(pos -> {
                ChunkHolder h = this.getVisibleChunkIfPresent(pos);
                if (h != null) {
                    LevelChunk c = h.getTickingChunk();
                    if (c != null) list.add(c); else pending.add(h);
                }
            });
            techperf$chunks = list.toArray(new LevelChunk[0]);
            techperf$pending = pending.toArray(new ChunkHolder[0]);
            techperf$trackerMods = tm; techperf$holderMods = hm; techperf$builtMapMods = techperf$mapMods;
        } else if (Verify.ON) {
            ArrayList<LevelChunk> real = new ArrayList<>();
            original.call((Consumer<LevelChunk>) real::add);
            Verify.check("chunks.tickingList", real.equals(java.util.Arrays.asList(techperf$chunks)), real.size() + " vs " + techperf$chunks.length);
        }
        for (LevelChunk c : techperf$chunks) action.accept(c);
    }
}
