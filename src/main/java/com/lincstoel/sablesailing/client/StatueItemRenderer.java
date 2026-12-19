package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueItem;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.extensions.common.IClientItemExtensions;
import org.jetbrains.annotations.Nullable;

/**
 * Draws a statue item as the figure it places, carved as what it is and posed as it was, so that statues tell apart in
 * an inventory and the stonecutter's list. A statue of one block or three is drawn at the size of one of two.
 */
public final class StatueItemRenderer extends BlockEntityWithoutLevelRenderer {
    public static final IClientItemExtensions EXTENSIONS = new IClientItemExtensions() {
        private final StatueItemRenderer renderer = new StatueItemRenderer();

        @Override
        public BlockEntityWithoutLevelRenderer getCustomRenderer() {
            return renderer;
        }
    };

    @Nullable
    private FigureDrawer drawer;

    private StatueItemRenderer() {
        super(Minecraft.getInstance().getBlockEntityRenderDispatcher(), Minecraft.getInstance().getEntityModels());
    }

    @Override
    public void onResourceManagerReload(ResourceManager resources) {
        drawer = null;
    }

    @Override
    public void renderByItem(ItemStack stack, ItemDisplayContext context, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        if (drawer == null) {
            drawer = new FigureDrawer(Minecraft.getInstance().getEntityModels());
        }
        StatueModel model = StatueItem.model(stack);
        FigurePose posed = StatueItem.pose(stack);
        FigureRig rig = FigureRig.solve(posed != null ? posed : FigurePose.standing(model));
        float scale = 2f / model.segments();
        pose.pushPose();
        // The platform's top in the middle of the block's floor, the figure facing north as a block item's front does.
        pose.translate(0.5f, 0, 0.5f);
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.scale(scale, scale, scale);
        drawer.drawFigure(StatueBlockEntity.FIGURE, StatueBlockEntity.PLATFORM, null, BlockPos.ZERO, rig, pose, buffers,
                light);
        pose.popPose();
    }
}
