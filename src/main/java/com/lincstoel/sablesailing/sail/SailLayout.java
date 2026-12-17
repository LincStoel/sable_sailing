package com.lincstoel.sablesailing.sail;

import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a sail rolls up to. Positions are relative to the block the winch touches.
 *
 * <p>The rolls make one straight line through the block the winch touches, as long as the sail, and the rest of the sail,
 * whatever its shape, is drawn in towards them. Normally the line is along the edge that the winch is on. A winch mounted
 * flat against the cloth has no edge, so the sail gathers to the middle of the block it touches.
 *
 * @param compactAxis the axis the sail shrinks along
 * @param pivot where along that axis it shrinks to, within the block the winch touches
 * @param depthAxis the axis across both the rolls and the way the sail shrinks
 * @param depth how many blocks deep the sail is along that axis
 * @param depthPivot where along that axis it shrinks to, so that it ends up no deeper than a roll
 */
public record SailLayout(Axis compactAxis, double pivot, Axis depthAxis, int depth, double depthPivot, List<Roll> rolls) {
    /** @param along the positive direction the roll runs in */
    public record Roll(BlockPos pos, Direction along) {
    }

    /** @param facing from the winch to the sail */
    public static SailLayout of(Map<BlockPos, BlockState> blocks, Direction facing) {
        Axis front = facing.getAxis();
        Axis first = front == Axis.X ? Axis.Z : Axis.X;
        Axis second = front == Axis.Y ? Axis.Z : Axis.Y;
        Set<BlockPos> sail = blocks.keySet();
        int firstSize = max(sail, first) - min(sail, first) + 1;
        int secondSize = max(sail, second) - min(sail, second) + 1;

        BlockState touched = blocks.get(BlockPos.ZERO);
        Axis flat = touched == null ? null : SailBlocks.flatAxis(touched);
        boolean againstCloth = flat != null ? flat == front
                : sail.stream().allMatch(pos -> pos.get(front) == 0) && firstSize > 1 && secondSize > 1;

        // On an edge of equal length both ways, the rolls run up and down, unless that is across cloth lying flat.
        boolean alongFirst = firstSize != secondSize ? firstSize > secondSize : againstCloth || flat == second;
        Axis along = alongFirst ? first : second;
        Axis across = alongFirst ? second : first;
        // A stretch whose roll was broken has no blocks left to make one.
        List<Roll> rolls = sail.stream().map(pos -> pos.get(along)).distinct().sorted()
                .map(step -> new Roll(BlockPos.ZERO.relative(along, step), Direction.get(AxisDirection.POSITIVE, along))).toList();

        Axis compactAxis = againstCloth ? across : front;
        double pivot = againstCloth ? 0.5 : facing.getAxisDirection() == AxisDirection.POSITIVE ? 0 : 1;
        Axis depthAxis = againstCloth ? front : across;
        int nearest = min(sail, depthAxis);
        int depth = max(sail, depthAxis) - nearest + 1;
        return new SailLayout(compactAxis, pivot, depthAxis, depth, depth == 1 ? 0 : -nearest / (depth - 1.0), rolls);
    }

    private static int min(Set<BlockPos> sail, Axis axis) {
        return sail.stream().mapToInt(pos -> pos.get(axis)).min().orElse(0);
    }

    private static int max(Set<BlockPos> sail, Axis axis) {
        return sail.stream().mapToInt(pos -> pos.get(axis)).max().orElse(0);
    }
}
