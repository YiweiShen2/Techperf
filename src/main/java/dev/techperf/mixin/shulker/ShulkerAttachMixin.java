// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.shulker;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.shulker.AttachSpots;
import dev.techperf.shulker.ShulkerSpace;
import dev.techperf.util.Verify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Shulker;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** See AttachSpots: the block part of the attach tests comes from one lookup, entities and border are tested as usual. */
@Mixin(Shulker.class)
public abstract class ShulkerAttachMixin implements AttachSpots.Probe {
    @Unique private static final Direction[] FACES = Direction.values();

    @Shadow private boolean isPositionBlocked(BlockPos target) { throw new AssertionError(); }
    @Shadow public static AABB getProgressAabb(float scale, Direction direction, float progress, Vec3 pos) { throw new AssertionError(); }

    @Unique
    private static AABB techperf$openBox(Shulker self, BlockPos spot, Direction face) {
        return getProgressAabb(self.getScale(), face.getOpposite(), 1.0F, Vec3.atBottomCenterOf(spot)).deflate(1.0E-6);
    }

    @Override
    public int techperf$blockVerdict(BlockPos spot) {
        Shulker self = (Shulker) (Object) this;
        ServerLevel level = (ServerLevel) self.level();
        int v = level.noBlockCollision(self, new AABB(spot).deflate(1.0E-6)) ? AttachSpots.BOX_FREE : 0;
        if (isPositionBlocked(spot)) return v;
        for (Direction face : FACES)
            if (level.loadedAndEntityCanStandOnFace(spot.relative(face), self, face.getOpposite())
                    && level.noBlockCollision(self, techperf$openBox(self, spot, face))) v |= 1 << face.ordinal();
        return v;
    }

    @WrapOperation(method = "tick", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/monster/Shulker;canStayAt(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)Z"))
    private boolean techperf$stay(Shulker self, BlockPos spot, Direction face, Operation<Boolean> original) {
        int v = self.level() instanceof ServerLevel sl ? AttachSpots.verdict(sl, self, spot) : AttachSpots.UNKNOWN;
        if (v == AttachSpots.UNKNOWN) return original.call(self, spot, face);
        boolean stay = (v >> face.ordinal() & 1) != 0 && ShulkerSpace.noEntityOrBorder((ServerLevel) self.level(), self, techperf$openBox(self, spot, face));
        if (Verify.ON) Verify.check("shulker.stay", original.call(self, spot, face) == stay, spot);
        return stay;
    }

    @WrapOperation(method = {"findNewAttachment", "teleportSomewhere"}, require = 2, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/monster/Shulker;findAttachableSurface(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/core/Direction;"))
    private Direction techperf$surface(Shulker self, BlockPos spot, Operation<Direction> original) {
        int v = self.level() instanceof ServerLevel sl ? AttachSpots.verdict(sl, self, spot) : AttachSpots.UNKNOWN;
        if (v == AttachSpots.UNKNOWN) return original.call(self, spot);
        Direction found = null;
        for (Direction face : FACES)
            if ((v >> face.ordinal() & 1) != 0 && ShulkerSpace.noEntityOrBorder((ServerLevel) self.level(), self, techperf$openBox(self, spot, face))) { found = face; break; }
        if (Verify.ON) Verify.check("shulker.surface", original.call(self, spot) == found, spot);
        return found;
    }

    /** Runs before the border and collision tests of a spot; a spot no block-allowed face exists for can't be chosen. */
    @WrapOperation(method = "teleportSomewhere", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;isEmptyBlock(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean techperf$emptyAndUsable(Level level, BlockPos spot, Operation<Boolean> original) {
        if (!original.call(level, spot)) return false;
        if (!(level instanceof ServerLevel sl)) return true;
        int v = AttachSpots.verdict(sl, (Shulker) (Object) this, spot);
        if (v == AttachSpots.UNKNOWN) return true;
        boolean possible = (v & AttachSpots.BOX_FREE) != 0 && (v & 63) != 0;
        if (Verify.ON) Verify.check("shulker.spot", techperf$blockVerdict(spot) == v, spot);
        return possible;
    }
}
