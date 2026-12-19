package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import java.util.BitSet;

/**
 * Where water can and can't go in a ship. Each block is closed or open along each axis, so water can run over a slab
 * but not down through it. Two blocks that are open can still shut it out between them, if what one leaves open of the
 * side they share is filled by the other, as with a top slab next to a bottom slab.
 */
final class HullShape {
    static final int X = 1;
    static final int Y = 2;
    static final int Z = 4;
    static final int ALL = X | Y | Z;

    /** The blocks that are closed along every axis, with at least one empty block all the way around them. */
    final CellBox solid;
    /** Those that aren't air, but which water beside them would show through or past. */
    final BitSet seeThrough = new BitSet();
    /** Those that hold a fluid of the ship's own, such as in a pool. */
    final BitSet fluid = new BitSet();
    /** The quarters of their sides that blocks fill, as in {@link #quarter}. Only for those that aren't solid. */
    private final Int2IntOpenHashMap quarters = new Int2IntOpenHashMap();
    /** The blocks that those are known for. Nearly all the rest are air, so this saves looking for them there. */
    private final BitSet partial = new BitSet();
    private final BitSet closedX;
    private final BitSet closedY;
    private final BitSet closedZ;

    HullShape(CellBox solid) {
        this.solid = solid;
        closedX = (BitSet) solid.cells.clone();
        closedY = (BitSet) solid.cells.clone();
        closedZ = (BitSet) solid.cells.clone();
    }

    /** Closes a block along some of the axes. */
    void close(int cell, int axes) {
        if ((axes & X) != 0) {
            closedX.set(cell);
        }
        if ((axes & Y) != 0) {
            closedY.set(cell);
        }
        if ((axes & Z) != 0) {
            closedZ.set(cell);
        }
        if (axes == ALL) {
            solid.cells.set(cell);
        }
    }

    /**
     * The bit for a quarter of one of a block's sides.
     *
     * @param axis the axis that the side is at an end of
     * @param end 1 for the side at the far end of the axis, or 0
     * @param first 1 for the far half along the first of the other two axes, or 0
     * @param second the same for the last of them
     */
    static int quarter(int axis, int end, int first, int second) {
        return 1 << firstQuarter(axis, end) + 2 * first + second;
    }

    private static int firstQuarter(int axis, int end) {
        // The axes are 1, 2 and 4.
        return 4 * (2 * (axis >> 1) + end);
    }

    /** Notes down which quarters of its sides a block fills. */
    void fill(int cell, int filled) {
        if (filled != 0 && !solid.cells.get(cell)) {
            quarters.put(cell, filled);
            partial.set(cell);
        }
    }

    /** Whether water can't get from a block to the next one along an axis, whichever of them comes first. */
    boolean isShut(int cell, int next, int axis) {
        return isClosed(cell, axis) || isClosed(next, axis) || fit(Math.min(cell, next), Math.max(cell, next), axis);
    }

    /** Whether two blocks that are both open fill the whole of the side they share between them. */
    private boolean fit(int low, int high, int axis) {
        return partial.get(low) && partial.get(high) && (quarters.get(low) >> firstQuarter(axis, 1) & 15
                | quarters.get(high) >> firstQuarter(axis, 0) & 15) == 15;
    }

    boolean isClosed(int cell, int axis) {
        return (axis == X ? closedX : axis == Y ? closedY : closedZ).get(cell);
    }

    /** Whether there is nothing in it but air. */
    boolean isEmpty(int cell) {
        return !fluid.get(cell) && !closedX.get(cell) && !closedY.get(cell) && !closedZ.get(cell);
    }
}
