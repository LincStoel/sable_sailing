package com.lincstoel.sablesailing.hull;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import org.jetbrains.annotations.Nullable;

/**
 * Pockets that have just been opened up to each other, on the client. To the server they are one at once, with the water as
 * high everywhere, but here it takes a moment to run from one to the other through whatever was opened.
 */
final class WaterFlow {
    /** How much of the way the water goes in a tick. */
    private static final double SPEED = 0.06;
    /** How far the top of it goes in a tick at the least, in blocks. */
    private static final double SLOWEST = 0.01;
    /** How close the water has to be to where it is going, in blocks, for it to be there. */
    private static final double CLOSE = 0.03;
    /** How thick water is where it runs over an edge. */
    private static final double THIN = 0.15;
    /** How far falling water is from the sides of what it falls through, and from a wall it runs down. */
    private static final double INSET = 0.1;
    private static final double GAP = 0.02;
    private static final Direction[] SIDES = {Direction.WEST, Direction.EAST, Direction.NORTH, Direction.SOUTH};

    /** Part of a doorway or the like that is now open: a column of blocks, from bottom up to but not including top. */
    private record Gap(int x, int bottom, int z, int top, Beside[] sides, Beside below, Beside above) {
    }

    /**
     * What is next to a gap.
     *
     * @param part the pocket there, or null if there is none
     * @param gap whether it is another gap instead
     * @param floor how far down the pocket goes there
     */
    private record Beside(@Nullable ShownPocket part, boolean gap, int floor) {
        private static final Beside NOTHING = new Beside(null, false, 0);

        boolean isOpen() {
            return part != null || gap;
        }
    }

    private final AirPocket whole;
    private final List<ShownPocket> parts;
    private final List<Gap> gaps = new ArrayList<>();

    private WaterFlow(AirPocket whole, List<ShownPocket> parts) {
        this.whole = whole;
        this.parts = parts;
        CellBox air = whole.air();
        CellBox rest = new CellBox(air.minX, air.minY, air.minZ, air.sizeX, air.sizeY, air.sizeZ,
                (BitSet) air.cells.clone());
        for (int cell = air.cells.nextSetBit(0); cell >= 0; cell = air.cells.nextSetBit(cell + 1)) {
            if (partAt(air.x(cell), air.y(cell), air.z(cell)) != null) {
                rest.cells.clear(cell);
            }
        }
        for (int from = rest.cells.nextSetBit(0); from >= 0; ) {
            int to = Math.min(rest.cells.nextClearBit(from), (from / rest.sizeY + 1) * rest.sizeY);
            gaps.add(findGap(rest, rest.x(from), rest.y(from), rest.z(from), to - from));
            from = rest.cells.nextSetBit(to);
        }
    }

    /** Null if a pocket isn't made of several others, or there is nothing to see. */
    @Nullable
    static WaterFlow into(AirPocket whole, List<ShownPocket> before) {
        if (whole.up() != Direction.UP) {
            return null;
        }
        List<ShownPocket> parts = new ArrayList<>();
        boolean wet = whole.water() > 0;
        for (ShownPocket old : before) {
            int shared = old.pocket().space().countIn(whole.space());
            if (shared == 0) {
                continue;
            }
            if (shared < old.pocket().space().cells.cardinality() || old.up() != Direction.UP) {
                return null;
            }
            parts.add(old);
            wet |= old.water(1) > 0;
        }
        return wet && parts.size() > 1 ? new WaterFlow(whole, parts) : null;
    }

    List<ShownPocket> parts() {
        return parts;
    }

    /** @return whether the water is now as high everywhere */
    boolean tick() {
        if (whole.up() != Direction.UP) {
            return true;
        }
        double level = whole.waterLevel(whole.water());
        boolean done = true;
        for (ShownPocket part : parts) {
            AirPocket pocket = part.pocket();
            double goal = pocket.waterUpTo(whole.space().minY + level - pocket.space().minY);
            part.ease(goal, SPEED, SLOWEST);
            done &= Math.abs(goal - part.water(1)) <= CLOSE * pocket.surfaceSize(goal);
        }
        return done;
    }

    @Nullable
    private ShownPocket partAt(int x, int y, int z) {
        for (ShownPocket part : parts) {
            if (part.pocket().space().get(x, y, z)) {
                return part;
            }
        }
        return null;
    }

    private Gap findGap(CellBox rest, int x, int bottom, int z, int height) {
        Beside[] sides = new Beside[SIDES.length];
        for (int i = 0; i < SIDES.length; i++) {
            sides[i] = Beside.NOTHING;
            for (int y = bottom; y < bottom + height && !sides[i].isOpen(); y++) {
                sides[i] = beside(rest, x + SIDES[i].getStepX(), y, z + SIDES[i].getStepZ());
            }
        }
        return new Gap(x, bottom, z, bottom + height, sides, beside(rest, x, bottom - 1, z),
                beside(rest, x, bottom + height, z));
    }

    private Beside beside(CellBox rest, int x, int y, int z) {
        ShownPocket part = partAt(x, y, z);
        int floor = y;
        while (part != null && part.pocket().space().get(x, floor - 1, z)) {
            floor--;
        }
        return new Beside(part, rest.get(x, y, z), floor);
    }

    void draw(float partialTick, WaterQuads quads) {
        for (Gap gap : gaps) {
            draw(gap, partialTick, quads);
        }
    }

    private static double surface(Beside beside, float partialTick) {
        return beside.part == null ? Double.NEGATIVE_INFINITY : beside.part.surfaceY(partialTick);
    }

    private static void draw(Gap gap, float partialTick, WaterQuads quads) {
        BlockPos block = new BlockPos(gap.x, gap.bottom, gap.z);
        double height = gap.top - gap.bottom;
        double sum = 0;
        double highest = 0;
        int count = 0;
        double[] heights = new double[SIDES.length];
        for (int i = 0; i < SIDES.length; i++) {
            if (gap.sides[i].part != null) {
                heights[i] = Mth.clamp(surface(gap.sides[i], partialTick) - gap.bottom, 0, height);
                highest = Math.max(highest, heights[i]);
                sum += heights[i];
                count++;
            }
        }
        double below = surface(gap.below, partialTick);
        if (count == 0) {
            sum = Mth.clamp(below - gap.bottom, 0, height);
            highest = sum;
            count = 1;
        }
        double middle = sum / count;
        for (int i = 0; i < SIDES.length; i++) {
            Beside side = gap.sides[i];
            if (side.part == null) {
                heights[i] = side.gap ? middle : Double.NaN;
            } else if (heights[i] < Math.min(THIN, highest) && side.floor < gap.bottom) {
                heights[i] = Math.min(THIN, highest);
                fall(quads, block, i, -GAP, heights[i],
                        Math.max(surface(side, partialTick), side.floor) - gap.bottom);
            }
        }
        if (highest > 0 && middle < height) {
            top(quads, block, heights, middle);
        }
        // Down a hatch, from on deck or from the sides.
        boolean fromAbove = surface(gap.above, partialTick) > gap.top;
        if (gap.below.part != null && (fromAbove && below < gap.top || highest > 0 && below < gap.bottom)) {
            double to = Math.max(below, gap.below.floor) - gap.bottom;
            for (int i = 0; i < SIDES.length; i++) {
                fall(quads, block, i, INSET, fromAbove ? height : Math.min(THIN, highest), to);
            }
        }
    }

    /** The top of the water in a gap, sloping from one side to the other. */
    private static void top(WaterQuads quads, BlockPos block, double[] sides, double middle) {
        double northWest = corner(sides[0], sides[2], middle);
        double southWest = corner(sides[0], sides[3], middle);
        double southEast = corner(sides[1], sides[3], middle);
        double northEast = corner(sides[1], sides[2], middle);
        double east = (northWest + southWest - northEast - southEast) / 2;
        double south = (northWest + northEast - southWest - southEast) / 2;
        boolean flowing = Math.max(Math.abs(east), Math.abs(south)) > CLOSE;
        boolean alongX = Math.abs(east) > Math.abs(south);
        boolean back = (alongX ? east : south) < 0;
        double length = Math.sqrt(1 + Math.pow(alongX ? east : south, 2));
        double[] corners = new double[20];
        double[][] at = {{0, northWest, 0}, {0, southWest, 1}, {1, southEast, 1}, {1, northEast, 0}};
        for (int i = 0; i < at.length; i++) {
            double along = alongX ? at[i][0] : at[i][2];
            System.arraycopy(at[i], 0, corners, 5 * i, 3);
            corners[5 * i + 3] = alongX ? at[i][2] : at[i][0];
            // The texture is two blocks long.
            corners[5 * i + 4] = (back ? 1 - along : along) * Math.min(length, flowing ? 2 : 1);
        }
        quads.add(block, flowing, corners);
    }

    private static double corner(double one, double other, double middle) {
        return Double.isNaN(one) ? Double.isNaN(other) ? middle : other : Double.isNaN(other) ? one : (one + other) / 2;
    }

    /** A sheet of falling water along one side of a block. */
    private static void fall(WaterQuads quads, BlockPos block, int side, double inset, double from, double to) {
        double near = side % 2 == 0 ? inset : 1 - inset;
        for (double top = from; top > to; top -= 1) {
            double bottom = Math.max(top - 1, to);
            double v = top - bottom;
            if (side < 2) {
                quads.add(block, true, near, bottom, inset, 0, v, near, bottom, 1 - inset, 1, v, near, top, 1 - inset, 1, 0,
                        near, top, inset, 0, 0);
            } else {
                quads.add(block, true, inset, bottom, near, 0, v, 1 - inset, bottom, near, 1, v, 1 - inset, top, near, 1, 0,
                        inset, top, near, 0, 0);
            }
        }
    }
}
