package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SableSailing;
import it.unimi.dsi.fastutil.objects.Reference2IntOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Which ways each block lets water through. It can go along an axis unless the block fills its whole side as seen from
 * there, which is also how Create decides what the air from its fans gets past. So a shut trapdoor closes a hatch in the
 * floor, but not a porthole that it lies flat in.
 *
 * <p>It also works out which quarters of its sides a block fills, to tell where slabs and stairs fit together.
 */
final class Watertight {
    /** Blocks that let water through even though their shape would keep it out, such as bars. */
    static final TagKey<Block> NOT_WATERTIGHT = BlockTags.create(SableSailing.rl("not_watertight"));

    private static final int KNOWN = 8;
    private static final int SEE_THROUGH = 16;
    /** The quarters of its sides that a block fills start here. */
    private static final int QUARTERS = 8;
    /** How much there has to be of a block at one of its sides to keep water out there. */
    private static final double THICK = 1 / 32.0;

    private final BlockGetter level;
    /** The axes that blocks are closed along, the flags above, and the quarters of their sides that they fill. */
    private final Reference2IntOpenHashMap<BlockState> known = new Reference2IntOpenHashMap<>();

    Watertight(BlockGetter level) {
        this.level = level;
    }

    /** The axes that water can't go along, as in {@link HullShape}. */
    int closedAxes(BlockState state, BlockPos pos) {
        return state.isAir() ? 0 : look(state, pos) & HullShape.ALL;
    }

    /** The quarters of its sides that a block fills, as in {@link HullShape#quarter}. */
    int filledQuarters(BlockState state, BlockPos pos) {
        return state.isAir() ? 0 : look(state, pos) >>> QUARTERS;
    }

    /** Whether it makes no difference to the water which of two blocks there is. */
    boolean isAlike(BlockState one, BlockState other, BlockPos pos) {
        return look(one, pos) == look(other, pos);
    }

    /** Whether water beside it could be seen through or past it. */
    boolean isSeeThrough(BlockState state, BlockPos pos) {
        return state.isAir() || (look(state, pos) & SEE_THROUGH) != 0;
    }

    private int look(BlockState state, BlockPos pos) {
        int found = known.getInt(state);
        if (found == 0) {
            VoxelShape shape = state.is(NOT_WATERTIGHT) ? Shapes.empty() : state.getCollisionShape(level, pos);
            found = KNOWN | findClosedAxes(shape) | findFilledQuarters(shape) << QUARTERS
                    | (state.isSolidRender(level, pos) ? 0 : SEE_THROUGH);
            known.put(state, found);
        }
        return found;
    }

    private static int findClosedAxes(VoxelShape shape) {
        if (shape.isEmpty()) {
            return 0;
        }
        if (Block.isShapeFullBlock(shape)) {
            return HullShape.ALL;
        }
        return (isClosed(shape, Axis.X) ? HullShape.X : 0) | (isClosed(shape, Axis.Y) ? HullShape.Y : 0)
                | (isClosed(shape, Axis.Z) ? HullShape.Z : 0);
    }

    private static int findFilledQuarters(VoxelShape shape) {
        if (shape.isEmpty()) {
            return 0;
        }
        int filled = 0;
        for (int end = 0; end < 2; end++) {
            for (int first = 0; first < 2; first++) {
                for (int second = 0; second < 2; second++) {
                    double from = end * (1 - THICK);
                    double one = first / 2.0;
                    double two = second / 2.0;
                    if (fills(shape, from, one, two, THICK, 0.5, 0.5)) {
                        filled |= HullShape.quarter(HullShape.X, end, first, second);
                    }
                    if (fills(shape, one, from, two, 0.5, THICK, 0.5)) {
                        filled |= HullShape.quarter(HullShape.Y, end, first, second);
                    }
                    if (fills(shape, one, two, from, 0.5, 0.5, THICK)) {
                        filled |= HullShape.quarter(HullShape.Z, end, first, second);
                    }
                }
            }
        }
        return filled;
    }

    private static boolean fills(VoxelShape shape, double x, double y, double z, double sizeX, double sizeY, double sizeZ) {
        return !Shapes.joinIsNotEmpty(Shapes.create(x, y, z, x + sizeX, y + sizeY, z + sizeZ), shape, BooleanOp.ONLY_FIRST);
    }

    private static boolean isClosed(VoxelShape shape, Axis axis) {
        VoxelShape shadow = Shapes.empty();
        for (AABB box : shape.toAabbs()) {
            shadow = Shapes.or(shadow, switch (axis) {
                case X -> Shapes.create(0, box.minY, box.minZ, 1, box.maxY, box.maxZ);
                case Y -> Shapes.create(box.minX, 0, box.minZ, box.maxX, 1, box.maxZ);
                case Z -> Shapes.create(box.minX, box.minY, 0, box.maxX, box.maxY, 1);
            });
        }
        return !Shapes.joinIsNotEmpty(Shapes.block(), shadow, BooleanOp.ONLY_FIRST);
    }
}
