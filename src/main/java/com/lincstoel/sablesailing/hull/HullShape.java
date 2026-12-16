package com.lincstoel.sablesailing.hull;

import java.util.BitSet;

/**
 * Where water can and can't go in a ship. Each block is closed or open along each axis, so water can run over a slab
 * but not down through it.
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

    boolean isClosed(int cell, int axis) {
        return (axis == X ? closedX : axis == Y ? closedY : closedZ).get(cell);
    }

    /** Whether there is nothing in it but air. */
    boolean isEmpty(int cell) {
        return !fluid.get(cell) && !closedX.get(cell) && !closedY.get(cell) && !closedZ.get(cell);
    }
}
