// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.upkeep;

/**
 * LivingEntity.detectEquipmentUpdates skip: when every equipment slot holds the ItemStack.EMPTY instance (which can
 * never become non-empty) and so does every lastEquipmentItems entry (vanilla only stores copies there, and a copy of
 * an empty stack is EMPTY), collectEquipmentChanges finds no change (matches(EMPTY, EMPTY)) and returns null, so the
 * whole call does nothing. Off: -Dtechperf.noEquipEmptySkip=true.
 */
public final class EquipEmpty {
    private EquipEmpty() {}
    public static final boolean ENABLED = !Boolean.getBoolean("techperf.noEquipEmptySkip");
    public static long skips;
    public interface Holder { boolean techperf$allEmpty(); }
}
