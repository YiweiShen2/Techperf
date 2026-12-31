package dev.techperf.mixin.redstone;

import dev.techperf.redstone.WireMemo;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;

@Mixin(ServerLevel.class)
public class WireMemoLevelMixin implements WireMemo.Holder {
    @Unique private WireMemo techperf$wire;

    @Override public WireMemo techperf$wireMemo() {
        WireMemo w = techperf$wire;
        return w != null ? w : (techperf$wire = new WireMemo());
    }
}
