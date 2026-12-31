// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.upkeep;

import java.util.Map;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;

public interface FrostFlag {
    /** LivingEntity.SPEED_MODIFIER_POWDER_SNOW_ID. */
    Identifier POWDER_SNOW = Identifier.withDefaultNamespace("powder_snow");
    boolean techperf$mayHaveFrost();
    Map<Identifier, AttributeModifier> techperf$modifiers();
}
