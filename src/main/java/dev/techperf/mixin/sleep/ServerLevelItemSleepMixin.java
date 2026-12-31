// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.sleep;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.collide.ItemSleep;
import dev.techperf.stats.LagFinder;
import java.util.function.Consumer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.entity.EntityTickList;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** Sleeping items (see {@link ItemSleep}) take a short tick, at their usual place in the order. Off: -Dtechperf.noItemSleep=true. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelItemSleepMixin implements ItemSleep.Holder {
    @Unique private final ItemSleep techperf$itemSleep = new ItemSleep((ServerLevel) (Object) this);
    @Override public ItemSleep techperf$itemSleep() { return techperf$itemSleep; }

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/entity/EntityTickList;forEach(Ljava/util/function/Consumer;)V"))
    private void techperf$sleepers(EntityTickList list, Consumer<Entity> full, Operation<Void> original) {
        ItemSleep s = techperf$itemSleep;
        s.begin();
        if (!s.allowed) { original.call(list, full); return; }
        original.call(list, (Consumer<Entity>) e -> {
            if (e instanceof ItemSleep.Sleeper item) {
                if (!LagFinder.on()) { if (item.techperf$sleepTick(s)) return; }
                else {
                    long t0 = System.nanoTime();
                    if (item.techperf$sleepTick(s)) { LagFinder.entity((ServerLevel) (Object) this, e, System.nanoTime() - t0); return; }
                }
            }
            full.accept(e);
        });
    }
}
