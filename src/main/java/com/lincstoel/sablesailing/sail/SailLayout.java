package com.lincstoel.sablesailing.sail;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Where a sail rolls up to. Positions are relative to the block the winch touches.
 *
 * <p>Normally the winch is on an edge of the sail, and every block level with the one it touches becomes a roll, with
 * the rest of the sail, whatever its shape, drawn in towards them. A winch mounted flat against the cloth has no edge,
 * so the sail gathers to a line of rolls through the block it touches.
 *
 * @param compactAxis the axis the sail shrinks along
 * @param pivot where along that axis it shrinks to, within the block the winch touches
 */
public record SailLayout(Axis compactAxis, double pivot, List<Roll> rolls) {
    /** @param along the positive direction the roll runs in */
    public record Roll(BlockPos pos, Direction along) {
    }

    /** @param facing from the winch to the sail */
    public static SailLayout of(Map<BlockPos, BlockState> blocks, Direction facing) {
        Axis depth = facing.getAxis();
        Axis first = depth == Axis.X ? Axis.Z : Axis.X;
        Axis second = depth == Axis.Y ? Axis.Z : Axis.Y;
        Set<BlockPos> level = blocks.keySet().stream().filter(pos -> pos.get(depth) == 0).collect(Collectors.toSet());

        BlockState touched = blocks.get(BlockPos.ZERO);
        Axis flat = touched == null ? null : SailBlocks.flatAxis(touched);
        boolean againstCloth = flat != null ? flat == depth
                : level.size() == blocks.size() && extent(level, first) > 1 && extent(level, second) > 1;

        List<Roll> rolls = new ArrayList<>();
        if (againstCloth) {
            List<BlockPos> firstRun = run(level, first);
            List<BlockPos> secondRun = run(level, second);
            boolean alongFirst = firstRun.size() >= secondRun.size();
            Direction along = Direction.get(AxisDirection.POSITIVE, alongFirst ? first : second);
            (alongFirst ? firstRun : secondRun).forEach(pos -> rolls.add(new Roll(pos, along)));
            return new SailLayout(alongFirst ? second : first, 0.5, rolls);
        }
        Axis longest = extent(level, first) >= extent(level, second) ? first : second;
        Axis other = longest == first ? second : first;
        for (BlockPos pos : level) {
            // A block with neighbours on one side only follows them, so an L-shaped edge rolls around its corner.
            boolean onlyOther = hasNeighbour(level, pos, other) && !hasNeighbour(level, pos, longest);
            rolls.add(new Roll(pos, Direction.get(AxisDirection.POSITIVE, onlyOther ? other : longest)));
        }
        return new SailLayout(depth, facing.getAxisDirection() == AxisDirection.POSITIVE ? 0 : 1, rolls);
    }

    private static boolean hasNeighbour(Set<BlockPos> level, BlockPos pos, Axis axis) {
        return level.contains(pos.relative(axis, 1)) || level.contains(pos.relative(axis, -1));
    }

    private static int extent(Set<BlockPos> level, Axis axis) {
        int min = 0;
        int max = 0;
        for (BlockPos pos : level) {
            min = Math.min(min, pos.get(axis));
            max = Math.max(max, pos.get(axis));
        }
        return max - min + 1;
    }

    /** The unbroken line of blocks through the one the winch touches. */
    private static List<BlockPos> run(Set<BlockPos> level, Axis axis) {
        List<BlockPos> run = new ArrayList<>();
        run.add(BlockPos.ZERO);
        for (int step : new int[]{-1, 1}) {
            for (BlockPos pos = BlockPos.ZERO.relative(axis, step); level.contains(pos); pos = pos.relative(axis, step)) {
                run.add(pos);
            }
        }
        return run;
    }
}
