package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;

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
     * @param fluid those of them that hold a fluid of the ship's own instead of air, in the same box
     * @param shell blocks around the air that water would show through, such as glass and stairs, in the same box
     * @param openings the middle of each face water could come in by, as x, y and z in half blocks from the box's corner
     * @param breached whether this is an old pocket that the hull no longer keeps dry
     * @param shared how many blocks it has in common with each of the pockets from before
     * @param fromSea the blocks of it that the sea could get to before
     */
    record Found(CellBox space, BitSet fluid, BitSet shell, int[] openings, boolean breached, int[] shared,
            IntList fromSea) {
    }

    /**
     * @param pockets the breached ones first
     * @param outside everywhere that the sea can get to
     */
    record Result(List<Found> pockets, CellBox outside) {
    }

    private final HullShape hull;
    /** The hull's own box. */
    private final CellBox solid;
    private final List<CellBox> before;
    @Nullable
    private final CellBox outsideBefore;

    private HullSurvey(HullShape hull, List<CellBox> before, @Nullable CellBox outsideBefore) {
        this.hull = hull;
        solid = hull.solid;
        this.outsideBefore = outsideBefore;
        this.before = before;
    }

    /**
     * @param before the pockets from before, which never overlap
     * @param outsideBefore everywhere that the sea could get to before, or null if that isn't known
     */
    static Result survey(HullShape hull, List<CellBox> before, @Nullable CellBox outsideBefore) {
        return new HullSurvey(hull, before, outsideBefore).survey();
    }

    private Result survey() {
        List<CellBox> fresh = new ArrayList<>(HullScan.findPockets(hull));
        int[] freshAt = number(fresh);
        List<CellBox> breached = takeBreached(fresh, freshAt);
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
        CellBox outside = new CellBox(solid.minX, solid.minY, solid.minZ, solid.sizeX, solid.sizeY, solid.sizeZ);
        for (int cell = 0; cell < freshAt.length; cell++) {
            if (freshAt[cell] == 0 && spaceAt[cell] == 0 && !solid.cells.get(cell)) {
                outside.cells.set(cell);
            }
        }
        return new Result(found, outside);
    }

    private boolean wasOutside(int x, int y, int z) {
        return outsideBefore == null || !outsideBefore.contains(x, y, z) || outsideBefore.get(x, y, z);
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
    private List<CellBox> takeBreached(List<CellBox> fresh, int[] freshAt) {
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
                boolean air = false;
                for (int cell = old.cells.nextSetBit(0); cell >= 0; cell = old.cells.nextSetBit(cell + 1)) {
                    int x = old.x(cell);
                    int y = old.y(cell);
                    int z = old.z(cell);
                    if (!solid.contains(x, y, z)) {
                        // So much of the ship is gone that this is now beyond the end of it.
                        open = true;
                    } else if (!solid.get(x, y, z)) {
                        left.cells.set(cell);
                        int here = solid.index(x, y, z);
                        air |= !hull.fluid.get(here);
                        int number = freshAt[here];
                        numbers.add(number);
                        open |= taken[number];
                    }
                }
                if (open) {
                    unsure.remove(old);
                    if (air) {
                        breached.add(left);
                        numbers.forEach(number -> taken[number] = true);
                        changed = true;
                    }
                }
            }
        }
        int[] breachedAt = number(breached);
        for (int i = fresh.size(); i > 0; i--) {
            if (taken[i]) {
                takeRest(breached, breachedAt, fresh.remove(i - 1));
            }
        }
        return breached;
    }

    /**
     * Gives a breached pocket whatever else there is of a space it shares, such as where a block inside has been broken.
     * Left out, that would look like a part of the outside.
     */
    private void takeRest(List<CellBox> breached, int[] breachedAt, CellBox space) {
        int host = 0;
        IntArrayList rest = new IntArrayList();
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            int at = breachedAt[solid.index(space.x(cell), space.y(cell), space.z(cell))];
            if (at == 0) {
                rest.add(cell);
            } else if (host == 0) {
                host = at;
            }
        }
        if (host == 0 || rest.isEmpty()) {
            return;
        }
        CellBox old = breached.get(host - 1);
        int minX = Math.min(old.minX, space.minX - 1);
        int minY = Math.min(old.minY, space.minY - 1);
        int minZ = Math.min(old.minZ, space.minZ - 1);
        CellBox whole = new CellBox(minX, minY, minZ,
                Math.max(old.minX + old.sizeX, space.minX + space.sizeX + 1) - minX,
                Math.max(old.minY + old.sizeY, space.minY + space.sizeY + 1) - minY,
                Math.max(old.minZ + old.sizeZ, space.minZ + space.sizeZ + 1) - minZ);
        for (int cell = old.cells.nextSetBit(0); cell >= 0; cell = old.cells.nextSetBit(cell + 1)) {
            whole.set(old.x(cell), old.y(cell), old.z(cell));
        }
        rest.forEach(cell -> whole.set(space.x(cell), space.y(cell), space.z(cell)));
        breached.set(host - 1, whole);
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
        BitSet fluid = new BitSet();
        BitSet shell = new BitSet();
        IntArrayList openings = new IntArrayList();
        int[] shared = new int[before.size()];
        IntArrayList fromSea = new IntArrayList();
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            int x = space.x(cell);
            int y = space.y(cell);
            int z = space.z(cell);
            int here = solid.index(x, y, z);
            int old = beforeAt[here];
            if (hull.fluid.get(here)) {
                fluid.set(cell);
            }
            if (old > 0) {
                shared[old - 1]++;
            } else if (wasOutside(x, y, z) && !hull.fluid.get(here)) {
                fromSea.add(cell);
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
        return new Found(space, fluid, shell, openings.toIntArray(), breached, shared, fromSea);
    }
}
