package com.lincstoel.sablesailing.client.ponder;

import com.lincstoel.sablesailing.client.HalyardWinchRenderer;
import com.lincstoel.sablesailing.sail.HalyardWinchBlockEntity;
import com.lincstoel.sablesailing.sail.SailBlocks;
import com.lincstoel.sablesailing.sail.SailContraptionEntity;
import com.lincstoel.sablesailing.sail.SailLayout;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.AnimatedSceneElementBase;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

/**
 * A set sail being drawn in or let out by its Halyard Winch, for Ponder scenes, which have no contraptions to show it with.
 * It is squeezed towards the winch and its rolls grow along the edge just as the game draws them. While it is shown, the
 * scene's own blocks where the sail is should be air; once it is all the way in or out, they take over again.
 */
final class SetSail extends AnimatedSceneElementBase {
    private final BlockPos winch;
    private final Direction facing;
    private final BlockPos anchor;
    private final SailLayout layout;
    /** The bare cloth, from the block the winch touches. */
    private final Map<BlockPos, BlockState> cloth;
    /** The finished rolls, from the block the winch touches. */
    private final Map<SailLayout.Roll, BlockState> rolls = new HashMap<>();
    private float openness = 1;
    private float previous = 1;

    /**
     * @param facing from the winch to the sail
     * @param sail the sail's blocks as they are in the scene, frames and all
     */
    SetSail(BlockPos winch, Direction facing, Map<BlockPos, BlockState> sail) {
        this.winch = winch;
        this.facing = facing;
        anchor = winch.relative(facing);
        Map<BlockPos, BlockState> relative = new HashMap<>();
        sail.forEach((pos, state) -> relative.put(pos.subtract(anchor), state));
        layout = SailLayout.of(relative, facing);
        cloth = frameless(relative);
        List<StructureBlockInfo> blocks = relative.entrySet().stream()
                .map(block -> new StructureBlockInfo(block.getKey(), block.getValue(), null)).toList();
        HalyardWinchBlockEntity.shareOut(layout.rolls(), blocks).forEach((roll, share) ->
                rolls.put(roll, HalyardWinchBlockEntity.rollState(facing, roll, share)));
    }

    /** A set sail as it is drawn: bare cloth without its frames, stitched only round its outer edge. */
    static Map<BlockPos, BlockState> frameless(Map<BlockPos, BlockState> sail) {
        Map<BlockPos, BlockState> cloth = new HashMap<>();
        sail.forEach((pos, state) -> cloth.put(pos, SailBlocks.withoutFrame(state, side -> {
            BlockState next = sail.get(pos.relative(side));
            return next != null && SailBlocks.catchesWind(next);
        })));
        return cloth;
    }

    /** The sail's rolls as blocks in the scene, once it is all the way in. */
    Map<BlockPos, BlockState> rollBlocks() {
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        rolls.forEach((roll, state) -> blocks.put(anchor.offset(roll.pos()), state));
        return blocks;
    }

    @Override
    public void tick(PonderScene scene) {
        previous = openness;
    }

    @Override
    protected void renderLast(PonderLevel world, MultiBufferSource buffers, GuiGraphics graphics, float fade, float pt) {
        float now = Mth.lerp(pt, previous, openness);
        PoseStack pose = graphics.pose();
        if (now > 0) {
            int light = LevelRenderer.getLightColor(world, anchor);
            pose.pushPose();
            pose.translate(anchor.getX(), anchor.getY(), anchor.getZ());
            SailContraptionEntity.squeeze(pose, layout, now);
            cloth.forEach((pos, state) -> {
                pose.pushPose();
                pose.translate(pos.getX(), pos.getY(), pos.getZ());
                Minecraft.getInstance().getBlockRenderer().renderSingleBlock(state, pose, buffers, light,
                        OverlayTexture.NO_OVERLAY);
                pose.popPose();
            });
            pose.popPose();
        }
        if (now < 1) {
            pose.pushPose();
            pose.translate(winch.getX(), winch.getY(), winch.getZ());
            HalyardWinchRenderer.drawRolls(world, winch, facing, layout.compactAxis(), rolls, now, pose, buffers);
            pose.popPose();
        }
    }

    // Instructions

    /** Shows the sail this far out. */
    static void show(SceneBuilder scene, SetSail sail, float openness) {
        scene.addInstruction(ponder -> {
            sail.openness = sail.previous = openness;
            sail.forceApplyFade(1);
            sail.setVisible(true);
            ponder.addElement(sail);
        });
    }

    static void hide(SceneBuilder scene, SetSail sail) {
        scene.addInstruction(ponder -> sail.setVisible(false));
    }

    /** Takes the sail in or lets it out at an even pace, as the scene goes on. */
    static void reef(SceneBuilder scene, SetSail sail, float openness, int ticks) {
        scene.addInstruction(new Reef(sail, openness, ticks));
    }

    private static final class Reef extends TickingInstruction {
        private final SetSail sail;
        private final float to;
        private float from;

        Reef(SetSail sail, float to, int ticks) {
            super(false, ticks);
            this.sail = sail;
            this.to = to;
        }

        @Override
        protected void firstTick(PonderScene scene) {
            from = sail.openness;
        }

        @Override
        public void tick(PonderScene scene) {
            super.tick(scene);
            sail.openness = Mth.lerp(1 - remainingTicks / (float) totalTicks, from, to);
        }
    }
}
