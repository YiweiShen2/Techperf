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
