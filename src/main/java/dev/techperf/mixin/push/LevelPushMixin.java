// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.push;
import dev.techperf.dim.*;

import com.google.common.base.Predicates;
import dev.techperf.push.IndexedEntity;
import dev.techperf.push.IndexedSection;
import dev.techperf.push.FastPush;
import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Cramming lookup (LivingEntity.pushEntities -> Level.getPushableEntities) without scanning every entity in crowded
 * sections. Same sections in the same order, same bounding-box test, entities within a section in vanilla's insertion
 * order, the same predicate called on the same entities in the same order, dragon parts last: so the returned list,
 * and every push applied from it, is identical to vanilla.
 */
@Mixin(Level.class)
public abstract class LevelPushMixin {
    @Inject(method = "getPushableEntities", at = @At("HEAD"), cancellable = true)
    private void techperf$fastPushable(Entity pusher, AABB box, CallbackInfoReturnable<List<Entity>> cir) {
        if (!FastPush.INDEX || !((Object) this instanceof ServerLevel sl) || !SectionScan.usable(sl)) return;
        cir.setReturnValue(SectionScan.getPushable(sl, pusher, box));
    }
}
