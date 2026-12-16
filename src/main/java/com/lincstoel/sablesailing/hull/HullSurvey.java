package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Works out a ship's air pockets after its hull has changed, from how the hull is now and the pockets it had before. Like
 * {@link HullScan} it touches nothing but what it is given, so it can run in the background.
 *
 * <p>A hole below the rim of a hull means that {@link HullScan} no longer finds a dry space there, but the air doesn't
 * vanish the moment the hole is made. So a pocket that has lost any of its space to the outside is kept as it was, with
 * the hole as a new opening, until it has flooded or been patched.
 */
final class HullSurvey {
    /**
     * How many empty blocks make a space worth keeping track of. A gap of one between parts of a ship isn't, and nor is
     * the room left over in a floor of slabs.
     */
    private static final int SMALLEST = 2;
    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[] SIDE_AXES = {HullShape.X, HullShape.X, HullShape.Y, HullShape.Y, HullShape.Z, HullShape.Z};

    /**
     * @param space the blocks of air, with at least one block to spare on every side
     * @param shell blocks around the air that water would show through, such as glass and stairs, in the same box
     * @param openings the middle of each face water could come in by, as x, y and z in half blocks from the box's corner
     * @param breached whether this is an old pocket that the hull no longer keeps dry
     * @param shared how many blocks it has in common with each of the pockets from before
     * @param added the blocks of it that weren't in any pocket before
     */
    record Found(CellBox space, BitSet shell, int[] openings, boolean breached, int[] shared, IntList added) {
    }

    private final HullShape hull;
    /** The hull's own box. */
    private final CellBox solid;
    private final List<CellBox> before;

    private HullSurvey(HullShape hull, List<CellBox> before) {
        this.hull = hull;
        solid = hull.solid;
        this.before = before;
    }

    /** @param before the pockets from before, which never overlap */
    static List<Found> survey(HullShape hull, List<CellBox> before) {
        return new HullSurvey(hull, before).survey();
    }

    private List<Found> survey() {
        List<CellBox> fresh = new ArrayList<>(HullScan.findPockets(hull));
        List<CellBox> breached = takeBreached(fresh);
        // Not any sooner, or what is left of a hold that has been filled in would look like a part of the outside.
        fresh.removeIf(this::isTooSmall);

        List<CellBox> spaces = new ArrayList<>(breached);
        fresh.forEach(space -> spaces.add(roomier(space)));
        int[] spaceAt = number(spaces);
        int[] beforeAt = number(before);
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < spaces.size(); i++) {
            found.add(describe(spaces.get(i), spaceAt, beforeAt, i < breached.size()));
        }
        return found;
    }

    private boolean isTooSmall(CellBox space) {
        int empty = 0;
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            if (hull.isEmpty(solid.index(space.x(cell), space.y(cell), space.z(cell))) && ++empty == SMALLEST) {
                return false;
            }
        }
        return true;
    }

    /**
     * Finds the old pockets that have been opened to the sea, and takes out of {@code fresh} whatever they still cover.
     * A pocket that had been opened up to one of those is one too, as the space they now share was taken out.
     */
    private List<CellBox> takeBreached(List<CellBox> fresh) {
        int[] freshAt = number(fresh);
        boolean[] taken = new boolean[fresh.size() + 1];
        // Number 0 is the outside.
        taken[0] = true;
        List<CellBox> breached = new ArrayList<>();
        List<CellBox> unsure = new ArrayList<>(before);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (CellBox old : List.copyOf(unsure)) {
                CellBox left = new CellBox(old.minX, old.minY, old.minZ, old.sizeX, old.sizeY, old.sizeZ);
                IntArrayList numbers = new IntArrayList();
                boolean open = false;
                for (int cell = old.cells.nextSetBit(0); cell >= 0; cell = old.cells.nextSetBit(cell + 1)) {
                    int x = old.x(cell);
                    int y = old.y(cell);
                    int z = old.z(cell);
                    if (!solid.contains(x, y, z)) {
                        // So much of the ship is gone that this is now beyond the end of it.
                        open = true;
                    } else if (!solid.get(x, y, z)) {
                        left.cells.set(cell);
                        int number = freshAt[solid.index(x, y, z)];
                        numbers.add(number);
                        open |= taken[number];
                    }
                }
                if (open) {
                    unsure.remove(old);
                    if (!left.cells.isEmpty()) {
                        breached.add(left);
                        numbers.forEach(number -> taken[number] = true);
                        changed = true;
                    }
                }
            }
        }
        for (int i = fresh.size(); i > 0; i--) {
            if (taken[i]) {
                fresh.remove(i - 1);
            }
        }
        return breached;
    }

    /** Which of these spaces each block of the ship is in, counting from 1. */
    private int[] number(List<CellBox> spaces) {
        int[] numbers = new int[solid.volume()];
        for (int i = 0; i < spaces.size(); i++) {
            CellBox space = spaces.get(i);
            for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
                int x = space.x(cell);
                int y = space.y(cell);
                int z = space.z(cell);
                if (solid.contains(x, y, z)) {
                    numbers[solid.index(x, y, z)] = i + 1;
                }
            }
        }
        return numbers;
    }

    /** The same space in a box with a block to spare on every side. */
    private static CellBox roomier(CellBox space) {
        CellBox roomier = new CellBox(space.minX - 1, space.minY - 1, space.minZ - 1,
                space.sizeX + 2, space.sizeY + 2, space.sizeZ + 2);
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            roomier.set(space.x(cell), space.y(cell), space.z(cell));
        }
        return roomier;
    }

    private Found describe(CellBox space, int[] spaceAt, int[] beforeAt, boolean breached) {
        BitSet shell = new BitSet();
        IntArrayList openings = new IntArrayList();
        int[] shared = new int[before.size()];
        IntArrayList added = new IntArrayList();
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            int x = space.x(cell);
            int y = space.y(cell);
            int z = space.z(cell);
            int here = solid.index(x, y, z);
            int old = beforeAt[here];
            if (old > 0) {
                shared[old - 1]++;
            } else {
                added.add(cell);
            }
            for (int i = 0; i < SIDES.length; i++) {
                int[] side = SIDES[i];
                int nextX = x + side[0];
                int nextY = y + side[1];
                int nextZ = z + side[2];
                boolean inBox = solid.contains(nextX, nextY, nextZ);
                int next = inBox ? solid.index(nextX, nextY, nextZ) : -1;
                if (inBox && spaceAt[next] != 0) {
                    continue;
                }
                if (hull.isClosed(here, SIDE_AXES[i]) || inBox && hull.isClosed(next, SIDE_AXES[i])) {
                    if (inBox && hull.seeThrough.get(next)) {
                        shell.set(space.index(nextX, nextY, nextZ));
                    }
                } else {
                    openings.add((x - space.minX) * 2 + 1 + side[0]);
                    openings.add((y - space.minY) * 2 + 1 + side[1]);
                    openings.add((z - space.minZ) * 2 + 1 + side[2]);
                }
            }
        }
        return new Found(space, shell, openings.toIntArray(), breached, shared, added);
    }
}
