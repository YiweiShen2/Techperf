// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.dimt;

import dev.techperf.dim.DimThreads;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.CommandBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts loaded command blocks per level: a level with any never lets later levels start early. */
@Mixin(BlockEntity.class)
public abstract class DimCommandBlockCountMixin {
    @Shadow protected Level level;
    @Unique private ServerLevel techperf$countedIn;

    @Unique private void techperf$recount(boolean present) {
        if (!((Object) this instanceof CommandBlockEntity)) return;
        ServerLevel want = present && this.level instanceof ServerLevel sl ? sl : null;
        if (want == techperf$countedIn) return;
        if (techperf$countedIn != null) ((DimThreads.LevelHooks) techperf$countedIn).techperf$trackCommandBlock((BlockEntity) (Object) this, false);
        if (want != null) ((DimThreads.LevelHooks) want).techperf$trackCommandBlock((BlockEntity) (Object) this, true);
        techperf$countedIn = want;
    }

    @Inject(method = "setLevel", at = @At("TAIL"))
    private void techperf$setLevel(Level l, CallbackInfo ci) { techperf$recount(!((BlockEntity) (Object) this).isRemoved()); }

    @Inject(method = "setRemoved", at = @At("TAIL"))
    private void techperf$removed(CallbackInfo ci) { techperf$recount(false); }

    @Inject(method = "clearRemoved", at = @At("TAIL"))
    private void techperf$unremoved(CallbackInfo ci) { techperf$recount(true); }
}
