package com.lincstoel.sablesailing.mixin;

import com.mojang.blaze3d.shaders.Uniform;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.render.dispatcher.VanillaSubLevelRenderDispatcher;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Sable hides the sea from dry places by leaving out everything translucent in them, which would take the ship's own
 * stained glass with it. So this stops once the world has been drawn and it is the ships' turn.
 */
@Mixin(VanillaSubLevelRenderDispatcher.class)
abstract class ShipRendererMixin {
    @Inject(method = "renderSectionLayer", at = @At("HEAD"))
    private void sableSailing$showShipsTranslucentBlocks(Iterable<ClientSubLevel> ships, RenderType layer,
            ShaderInstance shader, double x, double y, double z, Matrix4f view, Matrix4f projection, float partialTick,
            CallbackInfo info) {
        Uniform hiding = layer == RenderType.translucent() ? shader.getUniform("SableWaterOcclusionEnabled") : null;
        if (hiding != null) {
            // Sable turns it back on for the next frame.
            hiding.set(0f);
            hiding.upload();
        }
    }
}
