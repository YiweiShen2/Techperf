// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.cmd;

import com.mojang.brigadier.StringReader;
import dev.techperf.util.Verify;
import java.util.HashMap;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;

/**
 * Two exact shortcuts for command parsing (command blocks re-parse their command on every run).
 *
 * 1. Selector names: EntitySelectorParser tries UUID.fromString(name) and catches the IllegalArgumentException for a
 *    player name. Building that exception (stack trace) is most of the cost. UUID.fromString throws for every string
 *    longer than 36 chars or without exactly four '-' (JDK fromString/fromString1), so for those we throw a shared
 *    exception without a stack trace; the vanilla catch block never looks at it.
 * 2. SNBT arguments: TagParser.parseCompoundAsArgument is a pure function of the text from the cursor. A successful
 *    parse is remembered as (text, start) -> (tag, end); a hit moves the cursor to end and returns a deep copy.
 *    Failures are never remembered. Per thread, bounded.
 */
public final class CmdFast {
    public static final boolean UUID_ON = !Boolean.getBoolean("techperf.noUuidFastReject");
    public static final boolean SNBT_ON = !Boolean.getBoolean("techperf.noSnbtMemo");
    public static long uuidSkips, snbtHits, snbtMisses;

    private static final IllegalArgumentException NOT_UUID = new IllegalArgumentException("Invalid UUID string") {
        @Override public synchronized Throwable fillInStackTrace() { return this; }
    };

    /** true when UUID.fromString(s) is certain to throw. */
    public static boolean surelyNotUuid(String s) {
        if (s.length() > 36) return true;
        int dashes = 0;
        for (int i = 0, n = s.length(); i < n; i++) if (s.charAt(i) == '-') dashes++;
        return dashes != 4;
    }

    public static UUID uuid(String s, java.util.function.Function<String, UUID> original) {
        if (UUID_ON && surelyNotUuid(s)) {
            if (Verify.ON) {
                boolean threw = false;
                try { original.apply(s); } catch (IllegalArgumentException e) { threw = true; }
                Verify.check("cmd.uuidReject", threw, s);
            }
            uuidSkips++;
            throw NOT_UUID;
        }
        return original.apply(s);
    }

    private record Key(String text, int start) {}
    private record Hit(CompoundTag tag, int end) {}
    private static final ThreadLocal<HashMap<Key, Hit>> SNBT = ThreadLocal.withInitial(HashMap::new);

    public interface Parse { CompoundTag run(StringReader r) throws com.mojang.brigadier.exceptions.CommandSyntaxException; }

    public static CompoundTag snbt(StringReader r, Parse original) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        if (!SNBT_ON) return original.run(r);
        HashMap<Key, Hit> m = SNBT.get();
        Key k = new Key(r.getString(), r.getCursor());
        Hit h = m.get(k);
        if (h != null) {
            if (Verify.ON) {
                CompoundTag fresh = original.run(r);
                Verify.check("cmd.snbtMemo", fresh.equals(h.tag) && r.getCursor() == h.end, k.text);
            }
            r.setCursor(h.end);
            snbtHits++;
            return h.tag.copy();
        }
        CompoundTag t = original.run(r);
        if (m.size() >= 512) m.clear();
        m.put(k, new Hit(t.copy(), r.getCursor()));
        snbtMisses++;
        return t;
    }
}
