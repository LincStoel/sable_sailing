package com.lincstoel.sablesailing.sail;

import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Cloth with no frame. It only exists as a model for set sails to be drawn with (see {@link SailBlocks#withoutFrame}). */
public class SailCanvasBlock extends Block {
    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /**
     * The sides stitched as an edge of the sail. They are the model's own sides, as it lies before the blockstate file
     * turns it from facing up to {@link #FACING}: {@link #worldSide} tells where each one ends up.
     */
    public static final Map<Direction, BooleanProperty> EDGES = Map.of(
            Direction.NORTH, BlockStateProperties.NORTH, Direction.SOUTH, BlockStateProperties.SOUTH,
            Direction.EAST, BlockStateProperties.EAST, Direction.WEST, BlockStateProperties.WEST);

    public SailCanvasBlock(Properties properties) {
        super(properties);
        BlockState state = defaultBlockState().setValue(COLOR, DyeColor.WHITE).setValue(FACING, Direction.UP);
        for (BooleanProperty edge : EDGES.values()) {
            state = state.setValue(edge, true);
        }
        registerDefaultState(state);
    }

    /** Where one of the model's sides is once the cloth faces the given way, following the turns in the blockstate file. */
    static Direction worldSide(Direction facing, Direction side) {
        int tips = facing == Direction.UP ? 0 : facing == Direction.DOWN ? 2 : 1;
        for (int i = 0; i < tips; i++) {
            side = switch (side) {
                case UP -> Direction.NORTH;
                case NORTH -> Direction.DOWN;
                case DOWN -> Direction.SOUTH;
                case SOUTH -> Direction.UP;
                default -> side;
            };
        }
        // Tipped on its side, the cloth faces north, and is then turned round to where it should face.
        for (Direction turned = Direction.NORTH; facing.getAxis() != Axis.Y && turned != facing; turned = turned.getClockWise()) {
            side = side.getAxis() == Axis.Y ? side : side.getClockWise();
        }
        return side;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(COLOR, FACING);
        EDGES.values().forEach(builder::add);
    }
}
