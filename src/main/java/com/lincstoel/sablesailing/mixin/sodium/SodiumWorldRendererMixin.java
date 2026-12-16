package com.lincstoel.sablesailing.mixin.sodium;

import com.lincstoel.sablesailing.client.sodium.SeaMask;
import net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.ChunkRenderMatrices;
import net.minecraft.client.renderer.RenderType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(SodiumWorldRenderer.class)
abstract class SodiumWorldRendererMixin {
    @Inject(method = "drawChunkLayer", at = @At("HEAD"))
    private void sableSailing$drawDryPlaces(RenderType layer, ChunkRenderMatrices matrices, double x, double y, double z,
            CallbackInfo info) {
        if (layer == RenderType.translucent()) {
            SeaMask.draw(matrices.modelView(), matrices.projection());
        }
    }
}
