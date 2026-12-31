// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntitySelector;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A mob that can pick up items reads only the grid cells around it instead of every dropped item in the section. Same
 * items in the same order. Off: -Dtechperf.noItemMergeLookup=true.
 */
@Mixin(Mob.class)
public class MobPickupLookupMixin {
    @Unique private static final boolean techperf$LOOKUP = !Boolean.getBoolean("techperf.noItemMergeLookup");

    @WrapOperation(method = "aiStep", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;)Ljava/util/List;"))
    private List<ItemEntity> techperf$itemsAround(Level level, Class<ItemEntity> type, AABB box, Operation<List<ItemEntity>> original) {
        if (!techperf$LOOKUP || type != ItemEntity.class || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return original.call(level, type, box);
        List<ItemEntity> out = SectionScan.getItems(sl, box, EntitySelector.NO_SPECTATORS);
        if (Verify.ON) {
            List<ItemEntity> ref = original.call(level, type, box);
            boolean same = ref.size() == out.size();
            for (int i = 0; same && i < ref.size(); i++) same = ref.get(i) == out.get(i);
            Verify.check("item.pickupList", same, this);
        }
        return out;
    }
}
