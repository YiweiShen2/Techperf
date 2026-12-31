// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.typed;

import dev.techperf.mixin.push.EntityManagerAccessor;
import dev.techperf.mixin.push.ServerLevelEntityAccessor;
import dev.techperf.push.SectionScan;
import dev.techperf.typed.CountedStorage;
import dev.techperf.typed.EntityCounts;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.profiling.Profiler;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Typed entity lookups (avoid-cat, look-for-villager, target-iron-golem, ...) when the level holds no entity that could
 * pass the type test: nothing would be found, so the section walk is skipped (the profiler counter vanilla bumps first
 * is still bumped). See EntityCounts.
 */
@Mixin(Level.class)
public abstract class LevelTypedLookupMixin {
    @Unique private static final ThreadLocal<Boolean> techperf$inner = new ThreadLocal<>();

    @Unique private EntityCounts techperf$counts() {
        if (!EntityCounts.ENABLED || !((Object) this instanceof ServerLevel sl) || !SectionScan.usable(sl)) return null;
        @SuppressWarnings("unchecked")
        Object storage = ((EntityManagerAccessor<Entity>) (Object) ((ServerLevelEntityAccessor) sl).techperf$entityManager()).techperf$sectionStorage();
        return ((CountedStorage) storage).techperf$counts();
    }

    @Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;Ljava/util/List;I)V", at = @At("HEAD"), cancellable = true)
    private <T extends Entity> void techperf$noneOfType(EntityTypeTest<Entity, T> test, AABB box, Predicate<? super T> pred, List<? super T> list, int max, CallbackInfo ci) {
        EntityCounts c = techperf$counts();
        if (c == null || c.mayContain(test)) return;
        if (Verify.ON && techperf$inner.get() == null) {
            List<T> ref = new ArrayList<>();
            techperf$inner.set(Boolean.TRUE);
            try { ((Level) (Object) this).getEntities(test, box, pred, ref, max); } finally { techperf$inner.remove(); }
            Verify.check("typed.noneOfType", ref.isEmpty(), test.getBaseClass());
        }
        if (techperf$inner.get() != null) return;
        EntityCounts.skips++;
        Profiler.get().incrementCounter("getEntities");
        ci.cancel();
    }

    @Inject(method = "hasEntities", at = @At("HEAD"), cancellable = true)
    private <T extends Entity> void techperf$noneOfTypeHas(EntityTypeTest<Entity, T> test, AABB box, Predicate<? super T> pred, CallbackInfoReturnable<Boolean> cir) {
        EntityCounts c = techperf$counts();
        if (c == null || c.mayContain(test) || techperf$inner.get() != null) return;
        if (Verify.ON) {
            techperf$inner.set(Boolean.TRUE);
            try { Verify.check("typed.noneOfTypeHas", !((Level) (Object) this).hasEntities(test, box, pred), test.getBaseClass()); } finally { techperf$inner.remove(); }
        }
        EntityCounts.skips++;
        Profiler.get().incrementCounter("hasEntities");
        cir.setReturnValue(false);
    }
}
