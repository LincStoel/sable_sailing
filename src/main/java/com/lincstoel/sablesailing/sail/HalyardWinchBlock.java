package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Takes in and lets out a sail that touches its front, or either side that its shaft doesn't come out of. Right-clicking it
 * assembles the sail like any Create contraption, and turning its shaft, or the one in its base, furls or unfurls it.
 */
public class HalyardWinchBlock extends DirectionalAxisKineticBlock implements IBE<HalyardWinchBlockEntity>,
        BlockSubLevelAssemblyListener {
    public HalyardWinchBlock(Properties properties) {
        super(properties);
    }

    /** Turns to the sail it is placed on, or else any sail beside it, or else away from the block it is placed on. */
    @Override
    protected Direction getFacingForPlacement(BlockPlaceContext context) {
        Direction clicked = context.getClickedFace().getOpposite();
        Direction facing = null;
        if (touchesSail(context, clicked)) {
            facing = clicked;
        } else {
            for (Direction side : Direction.values()) {
                if (facing == null && touchesSail(context, side)) {
                    facing = side;
                }
            }
        }
        if (facing == null) {
            facing = clicked.getOpposite();
        }
        return context.getPlayer() != null && context.getPlayer().isShiftKeyDown() ? facing.getOpposite() : facing;
    }

    /** The sides that a sail can be on, the front first: all but the back and the two ends of the shaft. */
    static List<Direction> sailSides(BlockState state) {
        Direction front = state.getValue(FACING);
        Direction.Axis shaft = ((HalyardWinchBlock) state.getBlock()).getRotationAxis(state);
        List<Direction> sides = new ArrayList<>();
        sides.add(front);
        for (Direction side : Direction.values()) {
            if (side.getAxis() != front.getAxis() && side.getAxis() != shaft) {
                sides.add(side);
            }
        }
        return sides;
    }

    /** The winch can be turned through its base too. */
    @Override
    public boolean hasShaftTowards(LevelReader level, BlockPos pos, BlockState state, Direction face) {
        return face == state.getValue(FACING).getOpposite() || super.hasShaftTowards(level, pos, state, face);
    }

    /** Create only compares the main shaft, but a winch can turn around that and take its base off what drives it. */
    @Override
    protected boolean areStatesKineticallyEquivalent(BlockState oldState, BlockState newState) {
        return super.areStatesKineticallyEquivalent(oldState, newState)
                && oldState.getValue(FACING) == newState.getValue(FACING);
    }

    private static boolean touchesSail(BlockPlaceContext context, Direction side) {
        return SailBlocks.catchesWind(context.getLevel().getBlockState(context.getClickedPos().relative(side)));
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (!player.mayBuild() || player.isShiftKeyDown()) {
            return ItemInteractionResult.FAIL;
        }
        if (!stack.isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (!level.isClientSide) {
            withBlockEntityDo(level, pos, winch -> winch.toggleAssembled(player));
        }
        return ItemInteractionResult.SUCCESS;
    }

    /** Turning the winch would leave its sail behind, so a set sail is unpacked first and a furled one holds it still. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        HalyardWinchBlockEntity winch = getBlockEntity(level, context.getClickedPos());
        if (winch != null && winch.isFurled()) {
            return InteractionResult.FAIL;
        }
        if (winch != null && !level.isClientSide) {
            winch.unpackSail();
        }
        return super.onWrenched(state, context);
    }

    @Override
    public void afterMove(ServerLevel from, ServerLevel to, BlockState state, BlockPos oldPos, BlockPos newPos) {
        // The old winch is still there, until all of the ship has been moved.
        withBlockEntityDo(from, oldPos, winch -> winch.takeGlueAlong(to, newPos.subtract(oldPos)));
    }

    @Override
    public Class<HalyardWinchBlockEntity> getBlockEntityClass() {
        return HalyardWinchBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends HalyardWinchBlockEntity> getBlockEntityType() {
        return SailingRegistry.HALYARD_WINCH_BE.get();
    }
}
