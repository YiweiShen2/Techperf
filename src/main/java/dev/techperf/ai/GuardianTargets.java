// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.ai;

import dev.techperf.push.SectionScan;
import dev.techperf.typed.CountedStorage;
import dev.techperf.typed.EntityCounts;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Continuation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.animal.squid.Squid;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.entity.EntityTypeTest;
import net.minecraft.world.phys.AABB;

/**
 * A guardian looks for a target by listing every living entity within 16 blocks, mostly other guardians in a farm, and
 * then only accepts players, squid and axolotls. This lists just those, in the same order, so the same one is picked.
 * Off: -Dtechperf.noGuardianTargets=true.
 */
public final class GuardianTargets {
    private GuardianTargets() {}
    public static final boolean ON = EntityCounts.ENABLED && !Boolean.getBoolean("techperf.noGuardianTargets");
    private static final EntityTypeTest<net.minecraft.world.entity.Entity, Player> PLAYER = EntityTypeTest.forClass(Player.class);
    private static final EntityTypeTest<net.minecraft.world.entity.Entity, Squid> SQUID = EntityTypeTest.forClass(Squid.class);
    private static final EntityTypeTest<net.minecraft.world.entity.Entity, Axolotl> AXOLOTL = EntityTypeTest.forClass(Axolotl.class);

    /** Every player, squid and axolotl touching the box, in the order a lookup of all living entities finds them; null: ask vanilla. */
    public static List<LivingEntity> list(ServerLevel level, AABB box) {
        if (!SectionScan.usable(level)) return null;
        EntityCounts c = ((CountedStorage) SectionScan.storageOf(level)).techperf$counts();
        List<LivingEntity> out = new ArrayList<>(4);
        boolean squid = c.mayContain(SQUID), axolotl = c.mayContain(AXOLOTL);
        if (!squid && !axolotl && !c.mayContain(PLAYER)) return out;
        SectionScan.storageOf(level).forEachAccessibleNonEmptySection(box, s -> {
            int from = out.size();
            s.getEntities(PLAYER, box, e -> { out.add(e); return Continuation.CONTINUE; });
            boolean mixed = false;
            if (squid) { int n = out.size(); s.getEntities(SQUID, box, e -> { out.add(e); return Continuation.CONTINUE; }); mixed = n > from && out.size() > n; }
            if (axolotl) { int n = out.size(); s.getEntities(AXOLOTL, box, e -> { out.add(e); return Continuation.CONTINUE; }); mixed |= n > from && out.size() > n; }
            if (mixed) {   // two kinds in one section: take them in the section's own order
                while (out.size() > from) out.removeLast();
                s.getEntities(EntityTypeTest.forClass(LivingEntity.class), box, e -> { if (isTarget(e)) out.add(e); return Continuation.CONTINUE; });
            }
            return Continuation.CONTINUE;
        });
        return out;
    }

    public static boolean isTarget(LivingEntity e) { return e instanceof Player || e instanceof Squid || e instanceof Axolotl; }
}
