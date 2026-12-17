package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.client.HullCamera;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.client.Camera;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;

/** Makes it look like being under water to be under the water in a hull. */
@Mixin(Camera.class)
abstract class CameraMixin {
    @WrapMethod(method = "getFluidInCamera")
    private FogType sableSailing$seeHullWater(Operation<FogType> original) {
        return HullCamera.isUnderWater((Camera) (Object) this) ? FogType.WATER : original.call();
    }
}
