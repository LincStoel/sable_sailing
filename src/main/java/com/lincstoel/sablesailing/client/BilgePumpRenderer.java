package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.client.iris.PackWater;
import com.lincstoel.sablesailing.hull.BilgePumpBlockEntity;
import com.lincstoel.sablesailing.hull.ShownPocket;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.FastColor;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import org.joml.Vector3f;

/** Draws the pump's shaft, and the top of any water that has got into the ship. */
public class BilgePumpRenderer extends SmartBlockEntityRenderer<BilgePumpBlockEntity> {
    static final boolean IRIS = ModList.get().isLoaded("iris");

    public BilgePumpRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected void renderSafe(BilgePumpBlockEntity pump, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        super.renderSafe(pump, partialTick, pose, buffers, light, overlay);
        Axis axis = KineticBlockEntityRenderer.getRotationAxisOf(pump);
        KineticBlockEntityRenderer.renderRotatingKineticBlock(pump, KineticBlockEntityRenderer.shaft(axis), pose,
                buffers.getBuffer(RenderType.solid()), light);
        if (!SailingConfig.SHOW_HULLS.get()) {
            return;
        }
        boolean pack = IRIS && PackWater.isPackInUse();
        // Shader packs shade what is under water in ways of their own, and this would look like a solid sheet to them.
        if (pump.shownPockets().isEmpty() || pack && PackWater.isDrawingShadows()) {
            return;
        }
        // Sable only hides the sea from a hull where it is drawn with the world's own water, which neither of these is.
        VertexConsumer buffer = pack ? PackWater.buffer()
                : buffers.getBuffer(RenderType.entityTranslucent(InventoryMenu.BLOCK_ATLAS));
        int color = waterColor(pump);
        for (ShownPocket pocket : pump.shownPockets()) {
            for (ShownPocket part : pocket.parts()) {
                float height = part.surfaceHeight(partialTick);
                if (height > 0) {
                    renderWater(pump, part, height, color, pose, buffer, pack);
                }
            }
            if (Sable.HELPER.getContaining(pump) instanceof ClientSubLevel ship) {
                pocket.drawQuads(ship.renderPose(), partialTick, (block, flowing, corners) ->
                        renderQuad(pump, block, flowing, corners, color, pose, buffer, pack));
            }
        }
    }

    /** It is the colour of the sea around the ship, not of wherever Sable keeps the ship's blocks. */
    private static int waterColor(BilgePumpBlockEntity pump) {
        BlockPos origin = pump.getBlockPos();
        SubLevel ship = Sable.HELPER.getContaining(pump);
        BlockPos sea = ship == null ? origin
                : BlockPos.containing(ship.logicalPose().transformPosition(origin.getCenter()));
        return FastColor.ARGB32.opaque(BiomeColors.getAverageWaterColor(pump.getLevel(), sea));
    }

    /** @param twice whether to draw the back of it separately */
    private static void renderQuad(BilgePumpBlockEntity pump, BlockPos block, boolean flowing, double[] corners,
            int color, PoseStack pose, VertexConsumer buffer, boolean twice) {
        IClientFluidTypeExtensions water = IClientFluidTypeExtensions.of(Fluids.WATER);
        TextureAtlasSprite sprite = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(flowing ? water.getFlowingTexture() : water.getStillTexture());
        // Flowing water's texture covers two blocks each way.
        float size = flowing ? 0.5f : 1;
        int light = LevelRenderer.getLightColor(pump.getLevel(), block);
        BlockPos from = block.subtract(pump.getBlockPos());
        // Lit like the top of the water, so that they look like one.
        Vector3f normal = pose.last().transformNormal(0, 1, 0, new Vector3f());
        Vector3f at = new Vector3f();
        for (int vertex = 0; vertex < (twice ? 8 : 4); vertex++) {
            int i = 5 * (vertex < 4 ? vertex : 7 - vertex);
            pose.last().pose().transformPosition(from.getX() + (float) corners[i], from.getY() + (float) corners[i + 1],
                    from.getZ() + (float) corners[i + 2], at);
            buffer.addVertex(at.x, at.y, at.z, color, sprite.getU((float) corners[i + 3] * size),
                    sprite.getV((float) corners[i + 4] * size), OverlayTexture.NO_OVERLAY, light,
                    normal.x, normal.y, normal.z);
        }
    }

    private static void renderWater(BilgePumpBlockEntity pump, ShownPocket pocket, float height, int color,
            PoseStack pose, VertexConsumer buffer, boolean twice) {
        BlockPos origin = pump.getBlockPos();
        TextureAtlasSprite still = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
                .apply(IClientFluidTypeExtensions.of(Fluids.WATER).getStillTexture());
        Direction up = pocket.up();
        boolean upright = up.getAxisDirection() == Direction.AxisDirection.POSITIVE;
        float rise = upright ? height : 1 - height;
        Axis along = up.getAxis() == Axis.X ? Axis.Y : up.getAxis() == Axis.Y ? Axis.Z : Axis.X;
        Axis across = up.getAxis() == Axis.X ? Axis.Z : up.getAxis() == Axis.Y ? Axis.X : Axis.Y;
        // The four corners of any block's water are as far from the block wherever it is, so they are only worked out once.
        Vector3f[] corners = new Vector3f[4];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int i = 0; i < 4; i++) {
            // Anticlockwise as seen from above, whichever way that is.
            int turn = upright ? i : 3 - i;
            int a = turn == 1 || turn == 2 ? 1 : 0;
            int b = turn >= 2 ? 1 : 0;
            corners[i] = new Vector3f().setComponent(up.getAxis().ordinal(), rise).setComponent(along.ordinal(), a)
                    .setComponent(across.ordinal(), b);
            pose.last().pose().transformDirection(corners[i]);
            u[i] = still.getU(a);
            v[i] = still.getV(b);
        }
        Vector3f normal = pose.last().transformNormal(up.getStepX(), up.getStepY(), up.getStepZ(), new Vector3f());
        Vector3f at = new Vector3f();
        List<BlockPos> blocks = pocket.surface();
        int[] light = pocket.light(pump.getLevel().getGameTime(), block -> LevelRenderer.getLightColor(pump.getLevel(), block));
        for (int block = 0; block < light.length; block++) {
            BlockPos pos = blocks.get(block);
            pose.last().pose().transformPosition(pos.getX() - origin.getX(), pos.getY() - origin.getY(),
                    pos.getZ() - origin.getZ(), at);
            for (int vertex = 0; vertex < (twice ? 8 : 4); vertex++) {
                int i = vertex < 4 ? vertex : 7 - vertex;
                buffer.addVertex(at.x + corners[i].x, at.y + corners[i].y, at.z + corners[i].z, color, u[i], v[i],
                        OverlayTexture.NO_OVERLAY, light[block], normal.x, normal.y, normal.z);
            }
        }
    }

    /** As the water can be at the other end of the ship. */
    @Override
    public int getViewDistance() {
        return 256;
    }

    /** The water can be in view when the pump itself isn't. */
    @Override
    public boolean shouldRenderOffScreen(BilgePumpBlockEntity pump) {
        return !pump.shownPockets().isEmpty();
    }
}
