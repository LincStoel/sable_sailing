package com.lincstoel.sablesailing.mixin;

import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.shaders.Uniform;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable hides the sea from dry places by leaving out everything translucent in them, which would take the ship's own
 * stained glass with it. So this stops once the world has been drawn. It has to come before Sable draws the ships, at
 * the same place, hence the priority.
 */
@Mixin(value = LevelRenderer.class, priority = 900)
abstract class LevelRendererMixin {
    @Inject(method = "renderSectionLayer", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ShaderInstance;clear()V"))
    private void sableSailing$showShipsTranslucentBlocks(RenderType layer, double x, double y, double z, Matrix4f view,
            Matrix4f projection, CallbackInfo info, @Local ShaderInstance shader) {
        Uniform hiding = layer == RenderType.translucent() ? shader.getUniform("SableWaterOcclusionEnabled") : null;
        if (hiding != null) {
            // Sable turns it back on for the next frame.
            hiding.set(0f);
            hiding.upload();
        }
    }
}
