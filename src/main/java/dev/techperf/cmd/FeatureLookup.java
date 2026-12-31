// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.cmd;

import dev.techperf.util.Verify;
import java.util.function.Supplier;
import net.minecraft.core.HolderLookup;
import net.minecraft.world.flag.FeatureFlagSet;

/**
 * Before a command is read, ParseContext.of builds a map of all registries with disabled features filtered out. The map
 * holds the registries themselves (or live filtered views of them), so for the same source and the same feature flags a
 * new one answers exactly like the last one. A /reload makes a new source, which is seen by identity.
 * Off: -Dtechperf.noRegistryListMemo=true.
 */
public final class FeatureLookup {
    private FeatureLookup() {}
    public static final boolean ON = !Boolean.getBoolean("techperf.noRegistryListMemo");
    private record Last(HolderLookup.Provider source, FeatureFlagSet flags, HolderLookup.Provider result) {}
    /** Immutable, so dimensions on their own threads can share it. */
    private static volatile Last last;

    public static HolderLookup.Provider get(HolderLookup.Provider source, FeatureFlagSet flags, Supplier<HolderLookup.Provider> original) {
        if (!ON) return original.get();
        Last l = last;
        if (l != null && l.source == source && l.flags.equals(flags)) {
            if (Verify.ON) Verify.check("cmd.registryList", same(l.result, original.get()), flags);
            return l.result;
        }
        HolderLookup.Provider r = original.get();
        last = new Last(source, flags, r);
        return r;
    }

    private static boolean same(HolderLookup.Provider a, HolderLookup.Provider b) {
        var ka = a.listRegistryKeys().collect(java.util.stream.Collectors.toSet());
        if (!ka.equals(b.listRegistryKeys().collect(java.util.stream.Collectors.toSet()))) return false;
        for (var k : ka) {
            HolderLookup.RegistryLookup<?> x = a.lookupOrThrow(k), y = b.lookupOrThrow(k);
            // Filtered views are new objects each time: compare the registry behind them.
            if (x != y && !(x instanceof HolderLookup.RegistryLookup.Delegate<?> dx && y instanceof HolderLookup.RegistryLookup.Delegate<?> dy && dx.parent() == dy.parent())) return false;
        }
        return true;
    }
}
