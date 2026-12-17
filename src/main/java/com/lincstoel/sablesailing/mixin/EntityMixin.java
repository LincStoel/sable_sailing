package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.hull.HullWater;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForgeMod;
import net.neoforged.neoforge.fluids.FluidType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Has the water in a flooded hull feel like any other water: it can be swum in, slows down walking, and drowns. */
@Mixin(Entity.class)
abstract class EntityMixin {
    @Shadow
    private FluidType forgeFluidTypeOnEyes;

    @Shadow
    protected abstract void setFluidTypeHeight(FluidType type, double height);

    /** Goes around all of it, as Sable skips it for anyone in a layer of blocks that isn't full of water. */
    @WrapMethod(method = "updateFluidHeightAndDoFluidPushing(Lnet/minecraft/tags/TagKey;D)Z")
    private boolean sableSailing$feelHullWater(TagKey<Fluid> fluid, double push, Operation<Boolean> original) {
        boolean found = original.call(fluid, push);
        if (fluid != FluidTags.WATER) {
            return found;
        }
        Entity self = (Entity) (Object) this;
        HullWater water = HullWater.around(self);
        if (water == null) {
            return found;
        }
        setFluidTypeHeight(NeoForgeMod.WATER_TYPE.value(), water.depth());
        // As Sable does for water that is part of a ship, so that whoever swims in it is taken along.
        if (Sable.HELPER.getTrackingSubLevel(self) == null && Sable.HELPER.getContaining(self) != water.ship()) {
            ((EntityMovementExtension) self).sable$setTrackingSubLevel(water.ship());
        }
        return true;
    }

    @Inject(method = "updateFluidOnEyes", at = @At("TAIL"))
    private void sableSailing$seeHullWater(CallbackInfo info) {
        Entity self = (Entity) (Object) this;
        if (HullWater.at(self.level(), self.getEyePosition()) != null) {
            forgeFluidTypeOnEyes = NeoForgeMod.WATER_TYPE.value();
        }
    }

    /** Sable lets nobody swim in a layer of blocks that isn't full of water. */
    @WrapMethod(method = "updateSwimming")
    private void sableSailing$swimInHull(Operation<Void> original) {
        Entity self = (Entity) (Object) this;
        if (!self.isSprinting() || HullWater.around(self) == null) {
            original.call();
            return;
        }
        self.setSwimming((self.isSwimming() ? self.isInWater() : self.isUnderWater()) && !self.isPassenger());
    }

    /** For climbing out of the water, which takes a place that has none. The sea around the ship doesn't count. */
    @WrapOperation(method = "isFree(Lnet/minecraft/world/phys/AABB;)Z", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;containsAnyLiquid(Lnet/minecraft/world/phys/AABB;)Z"))
    private boolean sableSailing$climbOutOfHullWater(Level level, AABB box, Operation<Boolean> original) {
        if (HullWater.around((Entity) (Object) this) == null) {
            return original.call(level, box);
        }
        Vec3 middle = box.getCenter();
        return HullWater.at(level, new Vec3(middle.x, box.minY, middle.z)) != null;
    }
}
