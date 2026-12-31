// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.cmd;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.brigadier.StringReader;
import dev.techperf.cmd.CmdFast;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.TagParser;
import org.spongepowered.asm.mixin.Mixin;

@Mixin(TagParser.class)
public abstract class TagParserMemoMixin {
    @WrapMethod(method = "parseCompoundAsArgument")
    private static CompoundTag techperf$memo(StringReader reader, Operation<CompoundTag> original) throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        return CmdFast.snbt(reader, r -> original.call(r));
    }
}
