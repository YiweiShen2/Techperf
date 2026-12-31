// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.hopper;

import dev.techperf.push.SectionScan;
import dev.techperf.util.Verify;
import java.util.ArrayList;
import java.util.List;
import net.caffeinemc.mods.lithium.common.tracking.entity.SectionedItemEntityMovementTracker;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;

/**
 * Lithium's hopper looks through every dropped item in the chunk sections it touches. In a section with many items this
 * looks only at those near the hopper, in the same order. Without Lithium this mixin has no target.
 */
@Mixin(value = SectionedItemEntityMovementTracker.class, remap = false)
public abstract class HopperItemLookupMixin {
    @Unique private static final boolean TECHPERF$ON = !Boolean.getBoolean("techperf.noHopperLookup") && !SectionScan.NO_VANILLA_SECTIONS;

    @WrapMethod(method = "getEntities")
    private List<Entity> techperf$near(AABB area, Operation<List<Entity>> original) {
        if (!TECHPERF$ON) return original.call(area);
        TrackerAccessor self = (TrackerAccessor) this;
        if (self.techperf$clazz() != ItemEntity.class) return original.call(area);
        List<EntitySection<Entity>> sections = self.techperf$sections();
        boolean[] visible = self.techperf$visible();
        boolean crowded = false;
        for (int i = 0, n = sections.size(); i < n; i++) if (visible[i] && SectionScan.crowdedWithItems(sections.get(i))) { crowded = true; break; }
        if (!crowded) return original.call(area);
        ArrayList<Entity> out = new ArrayList<>();
        for (int i = 0, n = sections.size(); i < n; i++) if (visible[i]) SectionScan.addLiveItems(sections.get(i), area, out);
        if (Verify.ON) {
            List<Entity> ref = original.call(area);
            boolean same = ref.size() == out.size();
            for (int i = 0; same && i < ref.size(); i++) same = ref.get(i) == out.get(i);
            Verify.check("hopper.itemLookup", same, area + " " + ref.size() + " vs " + out.size());
        }
        return out;
    }
}
