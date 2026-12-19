package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Finds the spaces in a ship that stay dry. It only reads the {@link HullShape} it is given, so it can run on any thread.
 *
 * <p>The sea is raised around the ship one block at a time, and everywhere it can run to at each height is marked wet. A
 * block that is still dry once the sea has risen past it is below some rim that keeps the water out, or sealed in. So
 * one pass over the ship finds every open hull, up to the lowest point water could pour in, and every closed hold.
 */
final class HullScan {
    /** The dry spaces, each a box of its own. */
    static List<CellBox> findPockets(HullShape hull) {
        BitSet dry = findDry(hull);
        List<CellBox> pockets = new ArrayList<>();
        IntArrayList space = new IntArrayList();
        for (int start = dry.nextSetBit(0); start >= 0; start = dry.nextSetBit(start)) {
            pockets.add(takeSpace(hull, dry, start, space));
        }
        return pockets;
    }

    private static BitSet findDry(HullShape hull) {
        CellBox box = hull.solid;
        int stepX = box.sizeY * box.sizeZ;
        int stepZ = box.sizeY;
        BitSet dry = new BitSet(box.volume());
        // Blocks water can neither enter nor has entered yet are the ones left unset here.
        BitSet closed = (BitSet) box.cells.clone();
        IntArrayList now = new IntArrayList();
        IntArrayList above = new IntArrayList();
        for (int level = 0; level < box.sizeY; level++) {
            // The sea outside reaches every height, whether or not the water below could have run up to it.
            for (int x = 0; x < box.sizeX; x++) {
                reach(closed, now, x * stepX + level);
                reach(closed, now, x * stepX + (box.sizeZ - 1) * stepZ + level);
            }
            for (int z = 0; z < box.sizeZ; z++) {
                reach(closed, now, z * stepZ + level);
                reach(closed, now, (box.sizeX - 1) * stepX + z * stepZ + level);
            }
            while (!now.isEmpty()) {
                int cell = now.popInt();
                int y = cell % box.sizeY;
                // Anything the water only gets to now, though it lies lower, was dry until the sea rose this far.
                if (y < level) {
                    dry.set(cell);
                }
                int column = cell / box.sizeY;
                int z = column % box.sizeZ;
                int x = column / box.sizeZ;
                if (!hull.isClosed(cell, HullShape.X)) {
                    if (x > 0) {
                        run(hull, HullShape.X, closed, now, cell, cell - stepX);
                    }
                    if (x < box.sizeX - 1) {
                        run(hull, HullShape.X, closed, now, cell, cell + stepX);
                    }
                }
                if (!hull.isClosed(cell, HullShape.Z)) {
                    if (z > 0) {
                        run(hull, HullShape.Z, closed, now, cell, cell - stepZ);
                    }
                    if (z < box.sizeZ - 1) {
                        run(hull, HullShape.Z, closed, now, cell, cell + stepZ);
                    }
                }
                if (!hull.isClosed(cell, HullShape.Y)) {
                    if (y > 0) {
                        run(hull, HullShape.Y, closed, now, cell, cell - 1);
                    }
                    if (y < box.sizeY - 1) {
                        run(hull, HullShape.Y, closed, y < level ? now : above, cell, cell + 1);
                    }
                }
            }
            IntArrayList empty = now;
            now = above;
            above = empty;
        }
        // Whatever the water never got to is sealed in.
        closed.flip(0, box.volume());
        dry.or(closed);
        return dry;
    }

    /** Has water run along an axis from one block into the next, if nothing is in the way. */
    private static void run(HullShape hull, int axis, BitSet closed, IntArrayList queue, int cell, int next) {
        if (!closed.get(next) && !hull.isShut(cell, next, axis)) {
            reach(closed, queue, next);
        }
    }

    private static void reach(BitSet closed, IntArrayList queue, int cell) {
        if (!closed.get(cell)) {
            closed.set(cell);
            queue.add(cell);
        }
    }

    /** Moves the space that {@code start} is in out of {@code dry}. */
    private static CellBox takeSpace(HullShape hull, BitSet dry, int start, IntArrayList space) {
        CellBox box = hull.solid;
        int stepX = box.sizeY * box.sizeZ;
        int stepZ = box.sizeY;
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        space.clear();
        dry.clear(start);
        space.add(start);
        for (int i = 0; i < space.size(); i++) {
            int cell = space.getInt(i);
            int x = box.x(cell);
            int y = box.y(cell);
            int z = box.z(cell);
            minX = Math.min(minX, x);
            minY = Math.min(minY, y);
            minZ = Math.min(minZ, z);
            maxX = Math.max(maxX, x);
            maxY = Math.max(maxY, y);
            maxZ = Math.max(maxZ, z);
            // The empty blocks around the ship are never dry, so these can't run off the edge of the box.
            if (!hull.isClosed(cell, HullShape.X)) {
                take(hull, HullShape.X, dry, space, cell, cell - stepX);
                take(hull, HullShape.X, dry, space, cell, cell + stepX);
            }
            if (!hull.isClosed(cell, HullShape.Z)) {
                take(hull, HullShape.Z, dry, space, cell, cell - stepZ);
                take(hull, HullShape.Z, dry, space, cell, cell + stepZ);
            }
            if (!hull.isClosed(cell, HullShape.Y)) {
                take(hull, HullShape.Y, dry, space, cell, cell - 1);
                take(hull, HullShape.Y, dry, space, cell, cell + 1);
            }
        }
        CellBox pocket = new CellBox(minX, minY, minZ, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1);
        for (int i = 0; i < space.size(); i++) {
            int cell = space.getInt(i);
            pocket.set(box.x(cell), box.y(cell), box.z(cell));
        }
        return pocket;
    }

    private static void take(HullShape hull, int axis, BitSet dry, IntArrayList space, int cell, int next) {
        if (dry.get(next) && !hull.isShut(cell, next, axis)) {
            dry.clear(next);
            space.add(next);
        }
    }

    private HullScan() {
    }
}
