// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.typed;

import dev.techperf.typed.EnemyCounted;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Counts hostile mobs (Enemy) and guardian prey stored in each entity section, for GolemTargetSkipMixin. */
@Mixin(EntitySection.class)
public abstract class EntitySectionEnemyCountMixin<T extends EntityAccess> implements EnemyCounted {
    @Unique private int techperf$enemyCount;
    @Unique private int techperf$preyCount;
    @Unique private int techperf$hardCount;
    @Override public int techperf$hard() { return techperf$hardCount; }

    @Override public int techperf$enemies() { return techperf$enemyCount; }
    @Override public int techperf$guardianPrey() { return techperf$preyCount; }

    @Inject(method = "add", at = @At("HEAD"))
    private void techperf$addEnemy(T e, CallbackInfo ci) {
        if (e instanceof Enemy) techperf$enemyCount++;
        if (EnemyCounted.isGuardianPrey(e)) techperf$preyCount++;
        if (EnemyCounted.isHard(e)) { techperf$hardCount++; dev.techperf.collide.ItemSleep.SOLID.incrementAndGet(); }
    }

    @Inject(method = "remove", at = @At("RETURN"))
    private void techperf$removeEnemy(T e, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValueZ()) return;
        if (e instanceof Enemy) techperf$enemyCount--;
        if (EnemyCounted.isGuardianPrey(e)) techperf$preyCount--;
        if (EnemyCounted.isHard(e)) { techperf$hardCount--; dev.techperf.collide.ItemSleep.SOLID.incrementAndGet(); }
    }
}
