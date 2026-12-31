// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.lookup;

import dev.techperf.util.Verify;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntityLookup;
import net.minecraft.world.level.entity.EntityTypeTest;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * "Every entity of type X in this dimension" (selectors like @e[type=item], /kill, raids, dragon fights...) walks
 * every entity in vanilla and keeps the ones of that type. Here each type also has its own list, kept in the same
 * insertion order as vanilla's list, so walking it gives exactly the same entities in exactly the same order.
 * Only used for a plain EntityType test; class-based tests use vanilla's loop.
 */
@Mixin(EntityLookup.class)
public abstract class EntityLookupTypeIndexMixin<T extends EntityAccess> {
    @Shadow @Final private Int2ObjectMap<T> byId;
    @Unique private static final boolean ON = !Boolean.getBoolean("techperf.noTypeIndex");
    @Unique private final Reference2ObjectOpenHashMap<EntityType<?>, ObjectLinkedOpenHashSet<T>> techperf$byType = new Reference2ObjectOpenHashMap<>();

    @Inject(method = "add", at = @At("TAIL"))
    private void techperf$indexAdd(T t, CallbackInfo ci) {
        if (t instanceof Entity e && this.byId.get(e.getId()) == t) {
            this.techperf$byType.computeIfAbsent(e.getType(), k -> new ObjectLinkedOpenHashSet<>()).add(t);
        }
    }

    @Inject(method = "remove", at = @At("TAIL"))
    private void techperf$indexRemove(T t, CallbackInfo ci) {
        if (t instanceof Entity e) {
            ObjectLinkedOpenHashSet<T> s = this.techperf$byType.get(e.getType());
            if (s != null) s.remove(t);
        }
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "getEntities(Lnet/minecraft/world/level/entity/EntityTypeTest;Lnet/minecraft/util/AbortableIterationConsumer;)V", at = @At("HEAD"), cancellable = true)
    private <U extends T> void techperf$byTypeLookup(EntityTypeTest<T, U> test, AbortableIterationConsumer<U> consumer, CallbackInfo ci) {
        if (!ON || test == null || test.getClass() != EntityType.class) return;
        ObjectLinkedOpenHashSet<T> s = this.techperf$byType.get((EntityType<?>) (Object) test);
        if (Verify.ON) {
            List<T> ref = new ArrayList<>();
            for (T t : this.byId.values()) if (test.tryCast(t) != null) ref.add(t);
            List<T> fast = s == null ? List.of() : new ArrayList<>(s);
            Verify.check("lookup.byType", ref.equals(fast), "type=" + test + " ref=" + ref.size() + " fast=" + fast.size());
        }
        ci.cancel();
        if (s == null || s.isEmpty()) return;
        for (T t : s) {
            if (consumer.accept((U) t).shouldAbort()) return;
        }
    }
}
