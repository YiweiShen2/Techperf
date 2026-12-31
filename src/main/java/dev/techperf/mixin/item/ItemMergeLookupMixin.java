// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A dropped item looking for neighbours to merge with reads only the grid cells around it instead of every item in the
 * section. Same items in the same order. Off: -Dtechperf.noItemMergeLookup=true.
 */
@Mixin(ItemEntity.class)
public class ItemMergeLookupMixin {
    @Unique private static final boolean techperf$LOOKUP = !Boolean.getBoolean("techperf.noItemMergeLookup");

    /** Merging needs the same item, so ask that first: it is cheaper than isMergable. Off: -Dtechperf.noItemMergeFilter=true. */
    @Unique private static final boolean techperf$FILTER = !Boolean.getBoolean("techperf.noItemMergeFilter");

    @WrapOperation(method = "mergeWithNeighbours", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getEntitiesOfClass(Ljava/lang/Class;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;)Ljava/util/List;"))
    private List<ItemEntity> techperf$neighbours(Level level, Class<ItemEntity> type, AABB box, Predicate<ItemEntity> pred, Operation<List<ItemEntity>> original) {
        if (!techperf$LOOKUP || !(level instanceof ServerLevel sl) || !SectionScan.usable(sl)) return original.call(level, type, box, pred);
        net.minecraft.world.item.Item mine = ((ItemEntity) (Object) this).getItem().getItem();
        List<ItemEntity> out = SectionScan.getItems(sl, box, techperf$FILTER ? e -> e.getItem().getItem() == mine && pred.test(e) : pred);
        if (Verify.ON) {
            List<ItemEntity> ref = new java.util.ArrayList<>(original.call(level, type, box, pred));
            if (techperf$FILTER) ref.removeIf(e -> e.getItem().getItem() != mine);
            boolean same = ref.size() == out.size();
            for (int i = 0; same && i < ref.size(); i++) same = ref.get(i) == out.get(i);
            Verify.check("item.mergeList", same, this);
        }
        return out;
    }
}
