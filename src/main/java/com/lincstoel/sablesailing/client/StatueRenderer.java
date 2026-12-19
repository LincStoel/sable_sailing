package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.phys.AABB;

/** Draws a statue standing out from the face it was placed on. */
public class StatueRenderer implements BlockEntityRenderer<StatueBlockEntity> {
    private final FigureDrawer drawer;

    public StatueRenderer(BlockEntityRendererProvider.Context context) {
        drawer = new FigureDrawer(context.getModelSet());
    }

    @Override
    public void render(StatueBlockEntity statue, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        pose.pushPose();
        pose.mulPose(FigureRig.platformToBlock(statue.facing()));
        drawer.draw(statue, statue.rig(), pose, buffers, light, partialTick, true);
        pose.popPose();
    }

    /** A posed figure can reach well past its two blocks, and so can what it holds. */
    @Override
    public AABB getRenderBoundingBox(StatueBlockEntity statue) {
        return new AABB(statue.getBlockPos()).inflate(3);
    }
}
