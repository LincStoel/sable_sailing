package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.sail.FurledSailBlock;
import com.lincstoel.sablesailing.sail.HalyardWinchBlock;
import com.lincstoel.sablesailing.sail.HalyardWinchBlockEntity;
import com.lincstoel.sablesailing.sail.SailContraption;
import com.lincstoel.sablesailing.sail.SailLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import com.simibubi.create.foundation.blockEntity.renderer.SmartBlockEntityRenderer;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/** Draws the turning shafts and rope drum, and the rolls growing along the sail's edge while it is being taken in. */
public class HalyardWinchRenderer extends SmartBlockEntityRenderer<HalyardWinchBlockEntity> {
    private static final PartialModel DRUM = PartialModel.of(SableSailing.rl("block/halyard_winch/drum"));
    /** Rolls are drawn this much over size, so that none of their faces flicker against those of the sail inside them. */
    private static final float SNUG = 1.01f;

    /** The finished rolls of each sail, as working them out means looking over every block of it. */
    private final Map<SailContraption, Map<SailLayout.Roll, BlockState>> rolls = new WeakHashMap<>();

    public HalyardWinchRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    /** Partial models have to be named before the game loads its models. */
    static void loadModels() {
    }

    @Override
    protected void renderSafe(HalyardWinchBlockEntity winch, float partialTick, PoseStack pose,
            MultiBufferSource buffers, int light, int overlay) {
        super.renderSafe(winch, partialTick, pose, buffers, light, overlay);
        Axis axis = KineticBlockEntityRenderer.getRotationAxisOf(winch);
        VertexConsumer solid = buffers.getBuffer(RenderType.solid());
        KineticBlockEntityRenderer.renderRotatingKineticBlock(winch, KineticBlockEntityRenderer.shaft(axis), pose, solid, light);
        Direction base = winch.getBlockState().getValue(HalyardWinchBlock.FACING).getOpposite();
        KineticBlockEntityRenderer.kineticRotationTransform(
                CachedBuffers.partialFacing(AllPartialModels.SHAFT_HALF, winch.getBlockState(), base), winch, base.getAxis(),
                KineticBlockEntityRenderer.getAngleForBe(winch, winch.getBlockPos(), base.getAxis()), light)
                .renderInto(pose, solid);

        SuperByteBuffer drum = CachedBuffers.partial(DRUM, winch.getBlockState());
        KineticBlockEntityRenderer.standardKineticRotationTransform(drum, winch, light);
        // The drum is modelled lying along x.
        if (axis == Axis.Y) {
            drum.rotateCentered(Mth.HALF_PI, Direction.SOUTH);
        } else if (axis == Axis.Z) {
            drum.rotateCentered(Mth.HALF_PI, Direction.UP);
        }
        drum.renderInto(pose, buffers.getBuffer(RenderType.cutoutMipped()));

        float openness = winch.openness(partialTick);
        SailContraption sail = winch.sail();
        if (winch.isSet() && openness < 1 && sail != null) {
            renderRolls(winch, sail, openness, pose, buffers);
        }
    }

    private void renderRolls(HalyardWinchBlockEntity winch, SailContraption sail, float openness, PoseStack pose,
            MultiBufferSource buffers) {
        Direction facing = sail.getFacing();
        Map<SailLayout.Roll, BlockState> states =
                rolls.computeIfAbsent(sail, key -> findRolls(winch.getLevel(), winch.getBlockPos().relative(facing), key));
        if (states != null) {
            drawRolls(winch.getLevel(), winch.getBlockPos(), facing, sail.layout().compactAxis(), states, openness, pose,
                    buffers);
        }
    }

    /**
     * Draws a sail's rolls as they grow along its edge, from the winch's own corner.
     *
     * @param facing from the winch to the sail
     * @param states the finished rolls
     */
    public static void drawRolls(Level level, BlockPos winch, Direction facing, Axis compactAxis,
            Map<SailLayout.Roll, BlockState> states, float openness, PoseStack pose, MultiBufferSource buffers) {
        // A roll's width grows with the square root of the cloth wound into it.
        float size = Mth.sqrt(1 - openness);
        states.forEach((roll, state) -> {
            BlockPos offset = roll.pos().relative(facing);
            pose.pushPose();
            pose.translate(offset.getX() + 0.5, offset.getY() + 0.5, offset.getZ() + 0.5);
            Direction up = facing.getOpposite();
            pose.translate(up.getStepX() * 0.5, up.getStepY() * 0.5, up.getStepZ() * 0.5);
            Axis along = roll.along().getAxis();
            // A thick roll is wrapped right around the sail from the start, and only grows the way the sail is drawn in.
            boolean thick = state.getValue(FurledSailBlock.THICK);
            float[] scale = new float[3];
            for (Axis axis : Axis.values()) {
                scale[axis.ordinal()] = SNUG * (axis == along || thick && axis != compactAxis ? 1 : size);
            }
            pose.translate(up.getStepX() * (SNUG - 1) / 2, up.getStepY() * (SNUG - 1) / 2, up.getStepZ() * (SNUG - 1) / 2);
            pose.scale(scale[0], scale[1], scale[2]);
            pose.translate(-up.getStepX() * 0.5 - 0.5, -up.getStepY() * 0.5 - 0.5, -up.getStepZ() * 0.5 - 0.5);
            int light = LevelRenderer.getLightColor(level, winch.offset(offset));
            Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffers, light, OverlayTexture.NO_OVERLAY);
            pose.popPose();
        });
    }

    /** Null if there is no room for any, so that it's worked out again once something has been cleared away. */
    @Nullable
    private static Map<SailLayout.Roll, BlockState> findRolls(Level level, BlockPos anchor, SailContraption sail) {
        Map<SailLayout.Roll, BlockState> states = new HashMap<>();
        HalyardWinchBlockEntity.shareOut(level, anchor, sail).forEach((roll, blocks) ->
                states.put(roll, HalyardWinchBlockEntity.rollState(sail.getFacing(), roll, blocks)));
        return states.isEmpty() ? null : states;
    }

    @Override
    public boolean shouldRenderOffScreen(HalyardWinchBlockEntity winch) {
        return winch.isSet();
    }
}
