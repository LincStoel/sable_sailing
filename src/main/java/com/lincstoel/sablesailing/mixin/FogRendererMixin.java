package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.client.HullCamera;
import com.lincstoel.sablesailing.hull.ShownPocket;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraft.world.level.material.FogType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Sable keeps the sea's fog in places it keeps dry, which suits looking out of a submarine's windows. In an open hull it
 * would turn the sky dark blue for anyone standing below the waterline.
 */
@Mixin(FogRenderer.class)
abstract class FogRendererMixin {
    @WrapOperation(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/Camera;getFluidInCamera()Lnet/minecraft/world/level/material/FogType;"))
    private static FogType sableSailing$clearInOpenHull(Camera camera, Operation<FogType> original) {
        FogType fog = original.call(camera);
        Minecraft game = Minecraft.getInstance();
        return fog == FogType.WATER && game.level != null && ShownPocket.isInOpenHull(game.level, camera.getPosition())
                && !HullCamera.isUnderWater(camera) ? FogType.NONE : fog;
    }
}
