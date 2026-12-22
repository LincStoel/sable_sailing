package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.client.ponder.SceneWind;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlockEntity;
import com.lincstoel.sablesailing.wind.ClientWind;
import com.lincstoel.sablesailing.wind.Wind;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BannerRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.ModelBakery;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BannerPatternLayers;
import net.minecraft.world.phys.AABB;
import org.joml.Matrix4f;
import org.joml.Vector3d;

/** Draws a flagpole's banner, flown from the edge it normally hangs by and flat like any other banner. */
public class FlagpoleRenderer implements BlockEntityRenderer<FlagpoleBlockEntity> {
    /** The size vanilla draws a placed banner's cloth at, which makes it 5/6 of a block tall and 5/3 long when flown. */
    private static final float SCALE = 2 / 3f;
    /** The cloth starts at the face of the pole. */
    private static final float POLE_RADIUS = 2 / 16f;
    /** How far the flag's top edge hangs down with no wind, and the wind speed that holds it straight out. */
    private static final float LIMP_DEGREES = 60;
    private static final float STRAIGHT_SPEED = 9;

    private final ModelPart cloth;

    public FlagpoleRenderer(BlockEntityRendererProvider.Context context) {
        cloth = context.bakeLayer(ModelLayers.BANNER).getChild("flag");
    }

    @Override
    public void render(FlagpoleBlockEntity pole, float partialTick, PoseStack pose, MultiBufferSource buffers,
            int light, int overlay) {
        ItemStack banner = pole.getBanner();
        if (pole.getLevel() == null || !(banner.getItem() instanceof BannerItem item)) {
            return;
        }
        // A Ponder scene sets its own wind.
        SceneWind scene = SceneWind.in(pole.getLevel());
        float speed = scene != null ? scene.speed(partialTick) : ClientWind.speed(partialTick);
        Vector3d wind = Wind.velocity(scene != null ? scene.heading(partialTick) : ClientWind.heading(partialTick), 1);
        // On a ship, the world's wind has to be seen from the ship's own turned space.
        ClientSubLevel ship = scene != null ? null : Sable.HELPER.getContainingClient(pole);
        if (ship != null) {
            ship.renderPose().transformNormalInverse(wind);
        }
        float yaw = (float) Mth.atan2(-wind.z, wind.x);
        float sag = LIMP_DEGREES * Mth.DEG_TO_RAD * (1 - Mth.clamp(speed / STRAIGHT_SPEED, 0, 1));
        // The slight sway every banner has, out of step with its neighbours'.
        float time = pole.getLevel().getGameTime() % 24000 + partialTick + pole.getBlockPos().hashCode() % 100;
        float sway = Mth.sin(time * 0.1f) * 2.5f;

        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotation(yaw));
        pose.mulPose(Axis.YP.rotationDegrees(sway));
        pose.translate(POLE_RADIUS, 0, 0);
        // The top edge swings down from its corner at the pole and the cloth slants to follow, so that the edge along
        // the pole stays put. Turning the whole cloth would swing its lower corner through the pole.
        pose.mulPose(new Matrix4f().m00(Mth.cos(sag)).m01(-Mth.sin(sag)));
        // The model hangs down its y axis; turn that to run out along x.
        pose.mulPose(Axis.ZP.rotationDegrees(-90));
        pose.scale(SCALE, SCALE, SCALE);
        // It also sits 1.5 pixels off its own centre line.
        pose.translate(0, 0, 1.5 / 16);
        cloth.resetPose();
        cloth.setPos(0, 0, 0);
        BannerRenderer.renderPatterns(pose, buffers, light, overlay, cloth, ModelBakery.BANNER_BASE, true,
                item.getColor(), banner.getOrDefault(DataComponents.BANNER_PATTERNS, BannerPatternLayers.EMPTY));
        pose.popPose();
    }

    @Override
    public AABB getRenderBoundingBox(FlagpoleBlockEntity pole) {
        return new AABB(pole.getBlockPos()).inflate(2);
    }

    @Override
    public int getViewDistance() {
        return 256;
    }
}
