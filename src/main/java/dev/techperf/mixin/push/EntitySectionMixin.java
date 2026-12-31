// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;

import dev.techperf.push.IndexedEntity;
import dev.techperf.push.IndexedSection;
import dev.techperf.push.SectionIndex;
import net.minecraft.util.ClassInstanceMultiMap;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Gives each entity an insertion sequence number in its section (vanilla iterates a section in insertion order)
 * and keeps an optional column grid for crowded sections.
 */
@Mixin(EntitySection.class)
public abstract class EntitySectionMixin<T extends EntityAccess> implements IndexedSection, dev.techperf.typed.CountedSection {
    @Unique private dev.techperf.typed.EntityCounts techperf$counts;
    @Override public void techperf$setCounts(dev.techperf.typed.EntityCounts c) { this.techperf$counts = c; }
    @Shadow @Final private ClassInstanceMultiMap<T> storage;
    @Unique private SectionIndex techperf$grid;
    @Unique private long techperf$seqCounter;

    @Override public SectionIndex techperf$sectionIndex() { return this.techperf$grid; }
    @Override public Iterable<?> techperf$storage() { return this.storage; }

    @Inject(method = "add", at = @At("HEAD"))
    private void techperf$add(T t, CallbackInfo ci) {
        if (t instanceof Entity e) {
            if (this.techperf$counts != null) this.techperf$counts.add(e);
            IndexedEntity ie = (IndexedEntity) e;
            ie.techperf$setSeq(this.techperf$seqCounter++);
            ie.techperf$setCell(-1);
            ie.techperf$setSlot(-1);
            SectionIndex g = this.techperf$grid;
            ie.techperf$setIndex(g);
            if (g != null && g.active) g.insert(e);
        }
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void techperf$remove(T t, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValueZ() && t instanceof Entity e) {
            if (this.techperf$counts != null) this.techperf$counts.remove(e);
            IndexedEntity ie = (IndexedEntity) e;
            SectionIndex g = this.techperf$grid;
            if (g != null && ie.techperf$index() == g) {
                if (g.active) g.delete(e);
                ie.techperf$setIndex(null);
            }
            if (g != null && g.active && this.storage.isEmpty()) g.clear();
        }
    }

    @Override
    public boolean techperf$ensureIndex(int threshold) {
        SectionIndex g = this.techperf$grid;
        if (g != null && g.active) return true;
        if (this.storage.size() < threshold) return false;
        for (T t : this.storage) if (!(t instanceof Entity)) return false;
        boolean first = this.storage.iterator().hasNext();
        if (!first) return false;
        Entity any = (Entity) this.storage.iterator().next();
        if (g == null) {
            int sx = net.minecraft.core.SectionPos.blockToSectionCoord(any.getBlockX());
            int sz = net.minecraft.core.SectionPos.blockToSectionCoord(any.getBlockZ());
            this.techperf$grid = g = new SectionIndex(sx, sz);
        }
        g.active = true;
        for (T t : this.storage) {
            Entity e = (Entity) t;
            ((IndexedEntity) e).techperf$setIndex(g);
            g.insert(e);
        }
        return true;
    }
}
