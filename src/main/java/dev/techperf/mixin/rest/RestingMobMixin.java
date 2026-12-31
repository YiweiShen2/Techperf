// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.rest;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.techperf.collide.CollideCache;
import dev.techperf.rest.RestMemo;
import dev.techperf.tags.StateTagBits;
import dev.techperf.util.Verify;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeMap;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;

/**
 * Skips the movement step of a mob or armor stand that stands still on the ground, when it is certain to change nothing
 * (see {@link RestMemo}). Being pushed, walking, an effect, a changed attribute, a block change that matters, a boat or
 * shulker nearby, or a passenger all lead to the normal step.
 */
@Mixin(LivingEntity.class)
public abstract class RestingMobMixin extends Entity {
    private RestingMobMixin(EntityType<?> type, Level level) { super(type, level); }

    @Shadow protected boolean jumping;
    @Shadow private boolean discardFriction;
    @Shadow @Final private AttributeMap attributes;
    @Shadow @Final private Map<?, ?> activeEffects;
    @Shadow public abstract boolean onClimbable();

    @Unique private RestMemo techperf$rest;

    /** Pressed onto the ground by gravity alone, with nothing else going on. */
    @Unique private boolean techperf$resting() {
        Vec3 v = this.getDeltaMovement();
        EntityRestAccessor a = (EntityRestAccessor) this;
        return v.x == 0.0 && v.z == 0.0 && v.y < -0.002 && this.onGround() && !this.jumping && !this.noPhysics
                && this.verticalCollision && this.verticalCollisionBelow && !this.horizontalCollision && !this.minorHorizontalCollision
                && this.activeEffects.isEmpty() && !this.isPassenger() && this.getPassengers().isEmpty() && !this.discardFriction
                && !this.wasInPowderSnow && !this.isNoGravity() && !a.techperf$onGroundNoBlocks() && this.mainSupportingBlockPos.isPresent()
                && this.moveDist <= a.techperf$nextStep() && a.techperf$stuckSpeed().lengthSqr() <= 1.0E-7;
    }

    @Unique private boolean techperf$holds(RestMemo m) {
        return m.valid && m.level == this.level() && m.fallSpeed == this.getDeltaMovement().y && m.position.equals(this.position())
                && m.attributes == ((RestMemo.AttributeVersion) this.attributes).techperf$attributeVersion()
                && m.tagEpoch == StateTagBits.epoch && m.support.equals(this.mainSupportingBlockPos)
                && this.getInBlockState() == m.feet && m.sameBlocks(this.level())
                && ((CollideCache.Holder) this).techperf$collideCache().stillBlocked(this, m.fallSpeed);
    }

    @WrapMethod(method = "travelInAir")
    private void techperf$restingStep(Vec3 input, Operation<Void> original) {
        if (!RestMemo.ON || input.x != 0.0 || input.y != 0.0 || input.z != 0.0 || this.level().isClientSide()
                || !techperf$resting() || !RestMemo.plain((LivingEntity) (Object) this)) {
            original.call(input);
            return;
        }
        RestMemo m = techperf$rest;
        if (m != null && techperf$holds(m)) {
            RestMemo.skipped++;
            if (Verify.ON) {
                float moved = this.moveDist, flown = this.flyDist;
                original.call(input);
                Verify.check("rest.step", m.after.equals(this.getDeltaMovement()) && m.position.equals(this.position())
                        && m.support.equals(this.mainSupportingBlockPos) && moved == this.moveDist && flown == this.flyDist
                        && techperf$restingFlags(), this);
                return;
            }
            this.setDeltaMovement(m.after);
            return;
        }
        Vec3 position = this.position();
        double fallSpeed = this.getDeltaMovement().y;
        java.util.Optional<BlockPos> support = this.mainSupportingBlockPos;
        original.call(input);
        if (m != null) m.valid = false;
        // Remember this step if it changed nothing and the collision answer is remembered too.
        if (position != this.position() || !techperf$restingFlags() || !support.equals(this.mainSupportingBlockPos)
                || !((CollideCache.Holder) this).techperf$collideCache().stillBlocked(this, fallSpeed) || this.onClimbable()) return;
        if (m == null) techperf$rest = m = new RestMemo();
        Level level = this.level();
        EntityRestAccessor a = (EntityRestAccessor) this;
        BlockPos feet = this.blockPosition();
        m.count = 0;
        m.block(level, support.get());
        m.block(level, feet);
        m.block(level, a.techperf$onPosLegacy());
        m.block(level, a.techperf$posBelow());
        m.block(level, feet.below());
        m.feet = this.getInBlockState();
        m.level = level; m.position = position; m.fallSpeed = fallSpeed; m.after = this.getDeltaMovement(); m.support = support;
        m.attributes = ((RestMemo.AttributeVersion) this.attributes).techperf$attributeVersion();
        m.tagEpoch = StateTagBits.epoch;
        m.valid = true;
        RestMemo.recorded++;
    }

    @Unique private boolean techperf$restingFlags() {
        return this.onGround() && this.verticalCollision && this.verticalCollisionBelow && !this.horizontalCollision
                && !this.minorHorizontalCollision && !((EntityRestAccessor) this).techperf$onGroundNoBlocks() && this.mainSupportingBlockPos.isPresent();
    }
}
