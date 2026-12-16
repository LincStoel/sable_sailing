package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.api.contraption.BlockMovementChecks.CheckResult;
import com.simibubi.create.api.contraption.transformable.TransformableBlock;
import com.simibubi.create.content.contraptions.StructureTransform;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** A rolled-up stretch of sail, holding the blocks it is made of. Breaking it drops them. */
public class FurledSailBlock extends BaseEntityBlock implements TransformableBlock {
    public static final MapCodec<FurledSailBlock> CODEC = simpleCodec(FurledSailBlock::new);
    /** Towards the winch's side, which the roll sits snugly against. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /**
     * Which way the roll runs. It is a direction rather than an axis so that, with {@link #FACING}, it tells every
     * quarter turn apart: that is how a roll knows how it was turned when a ship or a bearing set it down at a new angle.
     */
    public static final DirectionProperty ALONG = DirectionProperty.create("along");
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    /** Whether full blocks such as wool are rolled up in it, which make a roll as wide as they are. */
    public static final BooleanProperty THICK = BooleanProperty.create("thick");

    public FurledSailBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(ALONG, Direction.EAST)
                .setValue(COLOR, DyeColor.WHITE).setValue(THICK, false));
    }

    /** Rolls hold on to the spar they hang from and to each other, so assembling a ship brings them along. */
    public static CheckResult isAttachedTowards(BlockState state, Level level, BlockPos pos, Direction direction) {
        if (!state.is(SailingRegistry.FURLED_SAIL)) {
            return CheckResult.PASS;
        }
        return CheckResult.of(direction == state.getValue(FACING)
                || direction.getAxis() == state.getValue(ALONG).getAxis()
                || level.getBlockEntity(pos) instanceof FurledSailBlockEntity roll
                        && level.getBlockEntity(pos.relative(direction)) instanceof FurledSailBlockEntity next
                        && roll.winch().equals(next.winch()));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, ALONG, COLOR, THICK);
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        if (state.getValue(THICK)) {
            return Shapes.block();
        }
        Direction facing = state.getValue(FACING);
        double[] min = new double[3];
        double[] max = new double[3];
        for (Axis axis : Axis.values()) {
            int i = axis.ordinal();
            if (axis == state.getValue(ALONG).getAxis()) {
                max[i] = 1;
            } else if (axis == facing.getAxis()) {
                boolean positive = facing.getAxisDirection() == Direction.AxisDirection.POSITIVE;
                min[i] = positive ? 5 / 16.0 : 0;
                max[i] = positive ? 1 : 11 / 16.0;
            } else {
                min[i] = 2 / 16.0;
                max[i] = 14 / 16.0;
            }
        }
        return Shapes.create(min[0], min[1], min[2], max[0], max[1], max[2]);
    }

    /** Keeps a thick roll, which fills its block, from casting a shadow that a thin one doesn't. */
    @Override
    protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)))
                .setValue(ALONG, rotation.rotate(state.getValue(ALONG)));
    }

    /** Turns the roll on one of Create's bearings, which may be lying on its side. */
    @Override
    public BlockState transform(BlockState state, StructureTransform transform) {
        if (transform.mirror != null) {
            state = mirror(state, transform.mirror);
        }
        return state.setValue(FACING, transform.rotateFacing(state.getValue(FACING)))
                .setValue(ALONG, transform.rotateFacing(state.getValue(ALONG)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(FACING)));
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        // Blocks being carried off by a contraption or a ship are removed "by piston": they take the sail with them.
        if (!state.is(newState.getBlock()) && !movedByPiston
                && level.getBlockEntity(pos) instanceof FurledSailBlockEntity roll) {
            roll.dropSails();
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return ItemStack.EMPTY;
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FurledSailBlockEntity(pos, state);
    }
}
