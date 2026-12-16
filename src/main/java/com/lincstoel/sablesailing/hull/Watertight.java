package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SableSailing;
import it.unimi.dsi.fastutil.objects.Reference2ByteOpenHashMap;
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
 */
final class Watertight {
    /** Blocks that let water through even though their shape would keep it out, such as bars. */
    static final TagKey<Block> NOT_WATERTIGHT = BlockTags.create(SableSailing.rl("not_watertight"));

    private static final byte KNOWN = 8;
    private static final byte SEE_THROUGH = 16;

    private final BlockGetter level;
    /** The axes that blocks are closed along, and the flags above. */
    private final Reference2ByteOpenHashMap<BlockState> known = new Reference2ByteOpenHashMap<>();

    Watertight(BlockGetter level) {
        this.level = level;
    }

    /** The axes that water can't go along, as in {@link HullShape}. */
    int closedAxes(BlockState state, BlockPos pos) {
        return state.isAir() ? 0 : look(state, pos) & HullShape.ALL;
    }

    /** Whether water beside it could be seen through or past it. */
    boolean isSeeThrough(BlockState state, BlockPos pos) {
        return state.isAir() || (look(state, pos) & SEE_THROUGH) != 0;
    }

    private byte look(BlockState state, BlockPos pos) {
        byte found = known.getByte(state);
        if (found == 0) {
            found = (byte) (KNOWN | findClosedAxes(state, pos) | (state.isSolidRender(level, pos) ? 0 : SEE_THROUGH));
            known.put(state, found);
        }
        return found;
    }

    private int findClosedAxes(BlockState state, BlockPos pos) {
        VoxelShape shape = state.getCollisionShape(level, pos);
        if (shape.isEmpty() || state.is(NOT_WATERTIGHT)) {
            return 0;
        }
        if (Block.isShapeFullBlock(shape)) {
            return HullShape.ALL;
        }
        return (isClosed(shape, Axis.X) ? HullShape.X : 0) | (isClosed(shape, Axis.Y) ? HullShape.Y : 0)
                | (isClosed(shape, Axis.Z) ? HullShape.Z : 0);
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
