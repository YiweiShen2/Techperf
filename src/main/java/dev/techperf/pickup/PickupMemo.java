// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.pickup;

import dev.techperf.util.Verify;
import java.lang.reflect.Method;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;

/**
 * Mob.aiStep's item pickup for mobs standing in piles of items they will never take (farm kill chambers).
 * <p>
 * Every tick a mob that can pick up loot calls pickUpItem on every item near it. pickUpItem copies the stack and calls
 * equipItemIfPossible, which works out the slot, compares the item with what the mob holds there (computing attribute
 * modifiers for both), and returns EMPTY when the mob does not want it. That EMPTY path changes nothing: no random
 * number, no equipment change. Its answer depends only on the item and its components, the items the mob holds in the
 * compared slots (and their components), the mob's attribute base values, and its baby/passenger state.
 * <p>
 * Each mob remembers its last few EMPTY answers together with all of those inputs. When pickUpItem is called with an
 * item that matches a remembered answer and all inputs are still the same, the call is skipped. Only for mob classes
 * that use Mob's own pickUpItem, equipItemIfPossible, canReplaceCurrentItem, canReplaceEqualItem, getPreferredWeaponType,
 * LivingEntity's canUseSlot, and Mob's or Zombie's canHoldItem. Off by default; on: -Dtechperf.pickupMemo=true.
 */
public final class PickupMemo {
    public static final boolean ENABLED = Boolean.getBoolean("techperf.pickupMemo"); // off by default: exact (0 mismatches in 31.6M checks) but no measurable gain on the gold farm
    public static long hits;
    private static final int SIZE = 6;

    private static final String[] MOB_METHODS, LIVING_METHODS, HOLD;
    static {
        boolean dev = true;   // 26.x: Mojang names at runtime
        MOB_METHODS = dev ? new String[]{"pickUpItem", "equipItemIfPossible", "canReplaceCurrentItem", "canReplaceEqualItem", "getPreferredWeaponType"}
                : new String[]{"method_5949", "method_24523", "method_5955", "method_26320", "method_65345"};
        LIVING_METHODS = dev ? new String[]{"canUseSlot"} : new String[]{"method_56991"};
        HOLD = dev ? new String[]{"canHoldItem"} : new String[]{"method_5939"};
    }
    private static final ClassValue<Boolean> ELIGIBLE = new ClassValue<>() {
        @Override protected Boolean computeValue(Class<?> c) {
            for (Class<?> k = c; k != null && k != Mob.class; k = k.getSuperclass()) {
                for (Method m : k.getDeclaredMethods()) {
                    String n = m.getName();
                    for (String s : MOB_METHODS) if (s.equals(n)) return false;
                    for (String s : LIVING_METHODS) if (s.equals(n)) return false;
                    if (k != net.minecraft.world.entity.monster.zombie.Zombie.class) for (String s : HOLD) if (s.equals(n)) return false;
                }
            }
            return true;
        }
    };
    public static boolean eligible(Mob m) { return ELIGIBLE.get(m.getClass()); }

    private static final class Entry {
        ItemStack cand, cur, main; EquipmentSlot slot; boolean baby, passenger; long attr;
    }
    private final Entry[] entries = new Entry[SIZE];
    private int next;

    /** Bumped whenever any attribute base value changes (the comparison reads base values only). */
    public static final java.util.concurrent.atomic.AtomicLong ATTR_VERSION = new java.util.concurrent.atomic.AtomicLong();

    /**
     * ItemStack.isSameItemSameComponents with a fast path: a PatchedDataComponentMap only shares its patch map with
     * another map (through copy() or asPatch()) after marking itself copy-on-write, and every change goes through
     * ensureMapOwnership first. So two stacks of the same item whose maps hold the very same patch map and prototype
     * have equal components.
     */
    private static boolean same(ItemStack a, ItemStack b) {
        if (a.getItem() == b.getItem()) {
            var pa = (dev.techperf.mixin.pickup.PatchedMapAccessor) (Object) a.getComponents();
            var pb = (dev.techperf.mixin.pickup.PatchedMapAccessor) (Object) b.getComponents();
            if (pa.techperf$patch() == pb.techperf$patch() && pa.techperf$prototype() == pb.techperf$prototype()) return true;
        }
        return ItemStack.isSameItemSameComponents(a, b);
    }

    /** True if equipItemIfPossible(copy of cand) is known to return EMPTY for this mob right now. */
    public boolean rejects(Mob m, ItemStack cand) {
        long attr = ATTR_VERSION.get();
        for (Entry e : entries) {
            if (e == null || e.attr != attr || !same(e.cand, cand)) continue;
            if (!same(e.cur, m.getItemBySlot(e.slot)) || !same(e.main, m.getItemBySlot(EquipmentSlot.MAINHAND))) continue;
            if (e.baby != m.isBaby() || e.passenger != m.isPassenger()) continue;
            return true;
        }
        return false;
    }

    /** Called after vanilla equipItemIfPossible returned EMPTY for cand (inputs are as they were during that call). */
    public void store(Mob m, ItemStack cand) {
        Entry e = new Entry();
        e.attr = ATTR_VERSION.get();
        e.cand = cand.copyWithCount(1);
        e.slot = m.getEquipmentSlotForItem(cand);
        e.cur = m.getItemBySlot(e.slot).copy();
        e.main = m.getItemBySlot(EquipmentSlot.MAINHAND).copy();
        e.baby = m.isBaby(); e.passenger = m.isPassenger();
        entries[next] = e; next = (next + 1) % SIZE;
    }

    /** Verify mode: recompute vanilla's decision without side effects. */
    public static void verify(Mob m, ItemStack cand, dev.techperf.mixin.pickup.MobPickupInvoker inv) {
        ItemStack c = cand.copy();
        EquipmentSlot slot = m.getEquipmentSlotForItem(c);
        boolean reject;
        if (!m.isEquippableInSlot(c, slot)) reject = true;
        else {
            ItemStack cur = m.getItemBySlot(slot);
            boolean bl = inv.techperf$canReplaceCurrentItem(c, cur, slot);
            if (slot.isArmor() && !bl) bl = m.getItemBySlot(EquipmentSlot.MAINHAND).isEmpty();
            reject = !(bl && m.canHoldItem(c));
        }
        Verify.check("pickup.memo", reject, m + " " + cand);
    }
}
