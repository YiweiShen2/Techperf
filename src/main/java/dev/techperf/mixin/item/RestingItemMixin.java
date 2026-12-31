// Copyright (c) 2026 YiweiShen2. TechPerf, https://github.com/YiweiShen2/Techperf. SPDX-License-Identifier: LGPL-3.0-only
package dev.techperf.mixin.item;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.techperf.collide.ItemSleep;
import dev.techperf.collide.RestItem;
import dev.techperf.dim.DimThreads;
import dev.techperf.mixin.inside.EntityMovementAccessor;
import dev.techperf.tnt.BlockEpoch;
import dev.techperf.util.Verify;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Dropped items that lie still: the questions about the blocks around them are answered from {@link RestItem}. Merging,
 * pickup, age and despawning run as always; the start of the tick, gravity and landing give the remembered result. Off: -Dtechperf.noRestItem=true.
 */
@Mixin(value = ItemEntity.class, priority = 1100)
public abstract class RestingItemMixin extends Entity implements ItemSleep.Sleeper {
    private RestingItemMixin(EntityType<?> type, Level level) { super(type, level); }

    @Unique private RestItem techperf$rest;
    @Unique private boolean techperf$quiet;
    @Unique private Vec3 techperf$before;

    @Override public boolean techperf$quiet() { return techperf$quiet; }
    @Override public RestItem techperf$restItem() { return techperf$rest; }

    /** Not burning, freezing, falling, riding, in a portal, in a fluid or stuck. */
    @Unique private boolean techperf$calm() {
        return this.onGround() && !this.noPhysics && this.getRemainingFireTicks() == 0 && this.fallDistance == 0.0 && techperf$plainData()
                && !this.isInPowderSnow && !this.wasInPowderSnow && this.portalProcess == null && !this.isPassenger();
    }
    // while the item is quiet nothing fills the list of fluids it touches, so this is asked once, when it comes to rest
    @Unique private boolean techperf$noFluid() { return ((FluidTrackersAccessor) this.fluidInteraction).techperf$trackers().isEmpty(); }

    /** 0: synched data changed since the last look, 1: plain, 2: plain but without gravity, 3: freezing, on fire, sprinting or swimming. */
    @Unique private byte techperf$data;
    @Override public void techperf$dataChanged() { techperf$data = 0; }
    @Unique private boolean techperf$plainData() {
        if (techperf$data == 0 || Verify.ON) {
            byte now = (byte) (this.getTicksFrozen() != 0 || this.getSharedFlag(FLAG_ONFIRE) || this.isSprinting() || this.isSwimming() ? 3 : this.isNoGravity() ? 2 : 1);
            if (Verify.ON && techperf$data != 0) Verify.check("restItem.data", now == techperf$data, this);
            techperf$data = now;
        }
        return techperf$data != 3;
    }

    /** The start of the tick finds nothing to do and leaves everything as it is, apart from one counter. */
    @Override
    public void baseTick() {
        if (!techperf$quiet || !RestItem.SLEEP) { super.baseTick(); return; }
        EntityRestAccessor a = (EntityRestAccessor) this;
        Vec3 speed;
        if (this.firstTick || this.boardingCooldown > 0 || a.techperf$portalCooldown() != 0 || a.techperf$visualFire()
                || a.techperf$knownPosition() != this.position() || (speed = a.techperf$knownSpeed()).x != 0.0 || speed.y != 0.0 || speed.z != 0.0) {
            super.baseTick();
            return;
        }
        int cooldown = a.techperf$extinguishCooldown() - 1;
        if (Verify.ON) {
            Vec3 position = this.position(), delta = this.getDeltaMovement();
            super.baseTick();
            speed = a.techperf$knownSpeed();
            Verify.check("restItem.base", a.techperf$extinguishCooldown() == cooldown && position == this.position() && position == a.techperf$knownPosition()
                    && speed.x == 0.0 && speed.y == 0.0 && speed.z == 0.0 && delta == this.getDeltaMovement() && techperf$calm() && techperf$noFluid()
                    && this.boardingCooldown <= 0 && a.techperf$portalCooldown() == 0 && !this.isRemoved(), this);
            return;
        }
        a.techperf$setExtinguishCooldown(cooldown);
    }

    @Override
    protected void applyGravity() {
        if (!techperf$quiet || !RestItem.SLEEP || techperf$data != 1) { super.applyGravity(); return; }
        Vec3 next = RestItem.fall(this.getDeltaMovement(), this.getDefaultGravity());
        if (Verify.ON) {
            super.applyGravity();
            Verify.check("restItem.gravity", RestItem.same(this.getDeltaMovement(), next), this);
            return;
        }
        this.setDeltaMovement(next);
    }

    @Unique private boolean techperf$landedAgain;
    /** The speed this tick's landing started with. */
    @Unique private Vec3 techperf$fell;

    @Override
    public void move(MoverType type, Vec3 vec) {
        if (!techperf$quiet || !RestItem.SLEEP || type != MoverType.SELF || vec != this.getDeltaMovement() || this.position() != techperf$before
                || this.horizontalCollision || !this.verticalCollisionBelow || this.stuckSpeedMultiplier != Vec3.ZERO) { super.move(type, vec); return; }
        techperf$fell = vec;
        RestItem r = techperf$rest;
        if (!r.landsLikeBefore(vec)) {
            super.move(type, vec);
            if (this.position() == techperf$before && techperf$landedState()) r.rememberLanding(vec, this.getDeltaMovement());
            return;
        }
        Vec3 after = r.landing(vec);
        if (Verify.ON) {
            var support = this.mainSupportingBlockPos;
            boolean needsSync = this.needsSync, syncPosition = this.syncPosition;
            super.move(type, vec);
            Verify.check("restItem.move", RestItem.same(this.getDeltaMovement(), after) && this.position() == techperf$before && techperf$landedState() && techperf$calm()
                    && this.minorHorizontalCollision == false && support.equals(this.mainSupportingBlockPos) && needsSync == this.needsSync && syncPosition == this.syncPosition, this);
            return;
        }
        this.setDeltaMovement(after);
        techperf$landedAgain = true;
    }
    @Unique private boolean techperf$landedState() {
        return this.onGround() && !this.horizontalCollision && this.verticalCollision && this.verticalCollisionBelow && !this.minorHorizontalCollision;
    }

    /** After a skipped landing the list of movements is still the one of the landing before, which was the same. */
    @Override
    protected void applyEffectsFromBlocks() {
        if (techperf$landedAgain) { techperf$landedAgain = false; return; }
        super.applyEffectsFromBlocks();
    }

    @Inject(method = "tick", at = @At("HEAD"))
    private void techperf$look(CallbackInfo ci) {
        techperf$quiet = false;
        techperf$fell = null;
        techperf$armed = false;
        if (!RestItem.ON || !(this.level() instanceof ServerLevel sl)) return;
        techperf$before = this.position();
        int stamp = ItemSleep.of(sl).now();
        RestItem r = techperf$rest;
        if (r != null && r.holds((ItemEntity) (Object) this)) techperf$quiet = techperf$calm();
        if (techperf$quiet) techperf$stamp = stamp;
    }

    @Inject(method = "tick", at = @At("RETURN"))
    private void techperf$remember(CallbackInfo ci) {
        boolean was = techperf$quiet;
        techperf$quiet = false;
        if (Verify.ON && techperf$guess != null) techperf$checkGuess();
        if (was && RestItem.SLEEP) techperf$fallAsleep();
        if (was || !RestItem.ON || this.position() != techperf$before || !(this.level() instanceof ServerLevel sl) || this.isRemoved() || !techperf$calm() || !techperf$noFluid()) return;
        RestItem r = techperf$rest;
        if (r == null) techperf$rest = r = new RestItem();
        r.record((ItemEntity) (Object) this, sl);
    }

    // ---- sleeping: see ItemSleep ----

    @Shadow private int age;
    @Shadow private int pickupDelay;

    @Unique private boolean techperf$armed;
    @Unique private int techperf$stamp, techperf$epoch, techperf$sleptAt = -1;
    @Unique private Vec3 techperf$speed, techperf$place;
    @Unique private AABB techperf$space;
    @Unique private ItemStack techperf$stack;
    @Override public int techperf$sleptAt() { return techperf$data == 1 ? techperf$sleptAt : -1; }

    /** After a full tick that found everything quiet. */
    @Unique private void techperf$fallAsleep() {
        RestItem r = techperf$rest;
        if (this.isRemoved() || this.position() != techperf$before || techperf$data != 1 || !techperf$landedState() || !techperf$calm() || !techperf$awakeNothing()
                || !RestItem.dust(this.getDeltaMovement())) return;
        if (techperf$fell != null && !r.settled()) {
            double drag = this.level().getBlockState(this.getBlockPosBelowThatAffectsMyMovement()).getBlock().getFriction() * this.getAirDrag();
            r.rememberSettled(techperf$fell, this.getDeltaMovement(), drag);
        }
        if (!r.settled()) return;
        techperf$epoch = r.epoch();
        techperf$speed = this.getDeltaMovement();
        techperf$place = this.position();
        techperf$space = this.getBoundingBox();
        techperf$stack = ((ItemEntity) (Object) this).getItem();
        techperf$armed = true;
    }

    /** Fields that would give the start of the tick something to do. */
    @Unique private boolean techperf$awakeNothing() {
        EntityRestAccessor a = (EntityRestAccessor) this;
        return !this.firstTick && !this.noPhysics && this.boardingCooldown <= 0 && a.techperf$portalCooldown() == 0 && a.techperf$invulnerableTime() <= 0 && !a.techperf$visualFire()
                && a.techperf$knownPosition() == this.position() && !this.isVehicle() && this.stuckSpeedMultiplier == Vec3.ZERO;
    }

    @Override
    public boolean techperf$sleepTick(ItemSleep level) {
        if (!techperf$armed) return false;
        int ticks = this.tickCount + 1, old = this.age;
        Vec3 speed = techperf$speed;
        if (techperf$stamp != level.now() || this.position() != techperf$place || this.getDeltaMovement() != speed || this.getBoundingBox() != techperf$space
                || techperf$data != 1 || ticks % 40 == 0 || old >= 5999 || this.isRemoved() || !techperf$calm() || !techperf$awakeNothing()
                || !techperf$landedState() || techperf$stack.isEmpty()) return false;
        int epoch = BlockEpoch.get();
        if (epoch != techperf$epoch) {
            if (!techperf$rest.blocksHold(epoch)) return false;
            techperf$epoch = epoch;
        }
        Vec3 next = RestItem.fall(speed, this.getDefaultGravity());
        boolean sync = false;
        if ((ticks + this.getId()) % 4 == 0) {
            RestItem r = techperf$rest;
            if (!r.landsLikeBefore(next)) return false;
            next = r.settle(next, DimThreads.fast && !Verify.ON);
            sync = next.subtract(speed).lengthSqr() > 0.01;
        }
        if (Verify.ON) {
            techperf$guess = new Object[] {ticks, this.pickupDelay > 0 && this.pickupDelay != 32767 ? this.pickupDelay - 1 : this.pickupDelay, old != -32768 ? old + 1 : old,
                    ((EntityRestAccessor) this).techperf$extinguishCooldown() - 1, next, this.needsSync || sync, this.syncPosition, this.mainSupportingBlockPos};
            return false;
        }
        this.tickCount = ticks;
        if (this.pickupDelay > 0 && this.pickupDelay != 32767) this.pickupDelay--;
        if (old != -32768) this.age = old + 1;
        EntityRestAccessor a = (EntityRestAccessor) this;
        a.techperf$setExtinguishCooldown(a.techperf$extinguishCooldown() - 1);
        this.yRotO = this.getYRot();
        this.xRotO = this.getXRot();
        this.setDeltaMovement(next);
        techperf$speed = next;
        // Telling clients about the fall-and-land cycle of an item that doesn't move is no use to them: not in fast mode.
        if (sync && !DimThreads.fast) this.needsSync = true;
        techperf$sleptAt = level.tickNo;
        ItemSleep.slept++;
        return true;
    }

    @Unique private Object[] techperf$guess;
    @Unique private void techperf$checkGuess() {
        Object[] g = techperf$guess;
        techperf$guess = null;
        Vec3 p = this.position();
        Object[] now = {this.tickCount, this.pickupDelay, this.age, ((EntityRestAccessor) this).techperf$extinguishCooldown(), g[4], this.needsSync, this.syncPosition, this.mainSupportingBlockPos};
        boolean same = java.util.Arrays.equals(g, now) && RestItem.same((Vec3) g[4], this.getDeltaMovement()) && p == techperf$place && this.getBoundingBox() == techperf$space
                && this.xo == p.x && this.yo == p.y && this.zo == p.z && this.xOld == p.x && this.yOld == p.y && this.zOld == p.z && this.yRotO == this.getYRot() && this.xRotO == this.getXRot()
                && techperf$landedState() && techperf$calm() && techperf$noFluid() && techperf$awakeNothing() && !this.isRemoved() && !techperf$stack.isEmpty();
        Verify.check("itemSleep.tick", same, this);
    }

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;noCollision(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean techperf$notStuck(Level level, Entity e, AABB box, Operation<Boolean> original) {
        if (!techperf$quiet) return original.call(level, e, box);
        if (Verify.ON) {
            boolean real = level.noCollision(e, box);
            Verify.check("restItem.noCollision", real, e);
            return real;
        }
        return true;
    }

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/item/ItemEntity;applyEffectsFromBlocksForLastMovements()V"))
    private void techperf$noEffects(ItemEntity self, Operation<Void> original) {
        if (!techperf$quiet || this.noPhysics || !(RestItem.SLEEP && techperf$rest.settled() || techperf$stayed())) { original.call(self); return; }
        if (Verify.ON) {
            Vec3 speed = this.getDeltaMovement(), position = this.position();
            original.call(self);
            Verify.check("restItem.effects", this.getRemainingFireTicks() == 0 && this.fallDistance == 0.0 && speed.equals(this.getDeltaMovement())
                    && position == this.position() && this.isAlive() && !this.isInPowderSnow && this.getTicksFrozen() == 0 && this.portalProcess == null, self);
        }
    }

    /** The last movements were no movements: every one starts and ends here. */
    @Unique private boolean techperf$stayed() {
        List<?> l = ((LastMovementsAccessor) this).techperf$lastMovements();
        Vec3 p = this.position();
        for (int i = 0, n = l.size(); i < n; i++) {
            EntityMovementAccessor m = (EntityMovementAccessor) l.get(i);
            Vec3 from = m.techperf$from(), to = m.techperf$to();
            if (from != p && !from.equals(p) || to != p && !to.equals(p)) return false;
        }
        return true;
    }

    @WrapOperation(method = "tick", require = 0, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/entity/item/ItemEntity;updateFluidInteraction()Z"))
    private boolean techperf$dry(ItemEntity self, Operation<Boolean> original) {
        // the item may have moved since the start of the tick
        if (!techperf$quiet || this.position() != techperf$before) return original.call(self);
        return Verify.ON ? RestItem.checkDry(self, original.call(self), ((FluidTrackersAccessor) this.fluidInteraction).techperf$trackers()) : false;
    }
}
