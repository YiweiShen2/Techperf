package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Awarding an advancement announces it to everyone and can run rewards. */
@Mixin(PlayerAdvancements.class)
public abstract class DimAdvancementsMixin {
    @Inject(method = "award", at = @At("HEAD"))
    private void techperf$award(AdvancementHolder a, String criterion, CallbackInfoReturnable<Boolean> cir) { DimThreads.shared("advancement"); }
}
