package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Works out a ship's air pockets after its hull has changed, from how the hull is now and the pockets it had before. Like
 * {@link HullScan} it touches nothing but what it is given, so it can run in the background.
 *
 * <p>A hole below the rim of a hull means that {@link HullScan} no longer finds a dry space there, but the air doesn't
 * vanish the moment the hole is made. So a pocket that has lost any of its space to the outside is kept as it was, with
 * the hole as a new opening, until it has flooded or been patched. Only the parts of it that the hull is no longer around
 * go at once, such as those above sides that have been taken down. If a door is opened between it and another pocket, the
 * two are one from then on, just as if there were no hole.
 */
final class HullSurvey {
    /**
     * How many empty blocks make a space worth keeping track of. A gap of one between parts of a ship isn't, and nor is
     * the room left over in a floor of slabs.
     */
    private static final int SMALLEST = 2;
    /** How many sides of an old pocket's block, out of its four sides and the bottom, there must still be some hull on. */
    private static final int ENOUGH_WALLS = 3;
    private static final int[][] SIDES = {{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};
    private static final int[] SIDE_AXES = {HullShape.X, HullShape.X, HullShape.Y, HullShape.Y, HullShape.Z, HullShape.Z};

    /**
     * @param space the blocks of air, with at least one block to spare on every side
     * @param fluid those of them that hold a fluid of the ship's own instead of air, in the same box
     * @param shell blocks around the air that the sea must be kept out of too, in the same box: those it would show through,
     *     such as glass and stairs, and those that would be just as dry if they were broken, such as in a bulkhead
     * @param openings the middle of each face water could come in by, as x, y and z in half blocks from the box's corner
     * @param breached whether this is an old pocket that the hull no longer keeps dry
     * @param fromSea the blocks of it that the sea could get to before
     */
    record Found(CellBox space, BitSet fluid, BitSet shell, int[] openings, boolean breached, IntList fromSea) {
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
    /** On how many sides of each block there is some hull, if that has been needed. */
    private byte @Nullable [] walls;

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
        int[] beforeAt = number(before);
        List<CellBox> breached = join(takeBreached(fresh, freshAt), freshAt, beforeAt);
        // Not any sooner, or what is left of a hold that has been filled in would look like a part of the outside.
        fresh.removeIf(this::isTooSmall);

        List<CellBox> spaces = new ArrayList<>(breached);
        fresh.forEach(space -> spaces.add(roomier(space)));
        int[] spaceAt = number(spaces);
        CellBox outside = new CellBox(solid.minX, solid.minY, solid.minZ, solid.sizeX, solid.sizeY, solid.sizeZ);
        for (int cell = 0; cell < freshAt.length; cell++) {
            if (freshAt[cell] == 0 && spaceAt[cell] == 0 && !solid.cells.get(cell)) {
                outside.cells.set(cell);
            }
        }
        List<Found> found = new ArrayList<>();
        for (int i = 0; i < spaces.size(); i++) {
            found.add(describe(spaces.get(i), spaceAt, beforeAt, outside, i < breached.size()));
        }
        return new Result(found, outside);
    }

    private boolean wasOutside(int x, int y, int z) {
        return outsideBefore == null || !outsideBefore.contains(x, y, z) || outsideBefore.get(x, y, z);
    }

    /** Whether there is still hull around a block that the sea can now get to, rather than only where a hull once was. */
    private boolean isInHull(int cell) {
        if (walls == null) {
            walls = new byte[solid.volume()];
            int alongX = solid.sizeY * solid.sizeZ;
            int alongZ = solid.sizeY;
            for (int x = 0; x < solid.sizeX; x++) {
                for (int z = 0; z < solid.sizeZ; z++) {
                    countWalls(x * alongX + z * alongZ, 1, solid.sizeY, HullShape.Y);
                }
            }
            for (int y = 0; y < solid.sizeY; y++) {
                for (int z = 0; z < solid.sizeZ; z++) {
                    int start = z * alongZ + y;
                    countWalls(start, alongX, solid.sizeX, HullShape.X);
                    countWalls(start + (solid.sizeX - 1) * alongX, -alongX, solid.sizeX, HullShape.X);
                }
                for (int x = 0; x < solid.sizeX; x++) {
                    int start = x * alongX + y;
                    countWalls(start, alongZ, solid.sizeZ, HullShape.Z);
                    countWalls(start + (solid.sizeZ - 1) * alongZ, -alongZ, solid.sizeZ, HullShape.Z);
                }
            }
        }
        return walls[cell] >= ENOUGH_WALLS;
    }

    /** Counts one for every block in a row that has some hull before it. */
    private void countWalls(int start, int step, int length, int axis) {
        boolean behind = false;
        for (int i = 1; i < length; i++) {
            int cell = start + i * step;
            behind = behind || hull.isShut(cell - step, cell, axis);
            if (behind) {
                walls[cell]++;
            }
        }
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
        List<CellBox> unsure = new ArrayList<>();
        before.forEach(old -> unsure.addAll(piecesOf(old, freshAt)));
        boolean changed = true;
        while (changed) {
            changed = false;
            for (CellBox old : List.copyOf(unsure)) {
                IntArrayList numbers = new IntArrayList();
                boolean open = false;
                boolean air = false;
                for (int cell = old.cells.nextSetBit(0); cell >= 0; cell = old.cells.nextSetBit(cell + 1)) {
                    int here = solid.index(old.x(cell), old.y(cell), old.z(cell));
                    air |= !hull.fluid.get(here);
                    numbers.add(freshAt[here]);
                    open |= taken[freshAt[here]];
                }
                if (open) {
                    unsure.remove(old);
                    if (air) {
                        breached.add(old);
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

    /** What is left of an old pocket, apart wherever it has been divided, so that shutting a door keeps a flood out. */
    private List<CellBox> piecesOf(CellBox old, int[] freshAt) {
        CellBox left = new CellBox(old.minX, old.minY, old.minZ, old.sizeX, old.sizeY, old.sizeZ);
        BitSet cells = new BitSet();
        for (int cell = old.cells.nextSetBit(0); cell >= 0; cell = old.cells.nextSetBit(cell + 1)) {
            int x = old.x(cell);
            int y = old.y(cell);
            int z = old.z(cell);
            // There may be so little of the ship left that this is now beyond the end of it.
            if (solid.contains(x, y, z) && !solid.get(x, y, z)) {
                int here = solid.index(x, y, z);
                if (freshAt[here] != 0 || isInHull(here)) {
                    left.cells.set(cell);
                    cells.set(here);
                }
            }
        }
        List<CellBox> pieces = new ArrayList<>();
        for (int start = cells.nextSetBit(0); start >= 0; start = cells.nextSetBit(start)) {
            IntArrayList piece = new IntArrayList();
            cells.clear(start);
            piece.add(start);
            for (int i = 0; i < piece.size(); i++) {
                int cell = piece.getInt(i);
                for (int j = 0; j < SIDES.length; j++) {
                    int x = solid.x(cell) + SIDES[j][0];
                    int y = solid.y(cell) + SIDES[j][1];
                    int z = solid.z(cell) + SIDES[j][2];
                    if (solid.contains(x, y, z) && cells.get(solid.index(x, y, z))
                            && !hull.isShut(cell, solid.index(x, y, z), SIDE_AXES[j])) {
                        cells.clear(solid.index(x, y, z));
                        piece.add(solid.index(x, y, z));
                    }
                }
            }
            if (piece.size() == left.cells.cardinality()) {
                // Still whole, so it keeps its box, or it would look like a new one.
                return List.of(left);
            }
            CellBox box = boxAround(piece);
            if (!isTooSmall(box)) {
                pieces.add(box);
            }
        }
        return pieces;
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

    /**
     * Puts breached pockets that now lead into each other together, along with any doorways and the like that have been
     * opened up inside them. Those look like a part of the outside, as the sea could get there through the hole.
     */
    private List<CellBox> join(List<CellBox> breached, int[] freshAt, int[] beforeAt) {
        int[] at = number(breached);
        int[] hosts = new int[breached.size() + 1];
        Arrays.setAll(hosts, i -> i);
        boolean[] changed = new boolean[hosts.length];
        IntArrayList cells = new IntArrayList();
        for (int cell = 0; cell < at.length; cell++) {
            if (at[cell] != 0) {
                cells.add(cell);
            }
        }
        for (int i = 0; i < cells.size(); i++) {
            int cell = cells.getInt(i);
            for (int j = 0; j < SIDES.length; j++) {
                int x = solid.x(cell) + SIDES[j][0];
                int y = solid.y(cell) + SIDES[j][1];
                int z = solid.z(cell) + SIDES[j][2];
                if (!solid.contains(x, y, z)) {
                    continue;
                }
                int next = solid.index(x, y, z);
                if (at[next] == at[cell] || hull.isShut(cell, next, SIDE_AXES[j])) {
                    continue;
                }
                int host = find(hosts, at[cell]);
                if (at[next] != 0) {
                    int other = find(hosts, at[next]);
                    if (other != host) {
                        hosts[other] = host;
                        changed[host] = true;
                    }
                } else if (freshAt[next] == 0 && beforeAt[next] == 0 && !wasOutside(x, y, z) && isInHull(next)
                        && !isOpenToSea(next, this::wasOutside)) {
                    at[next] = at[cell];
                    changed[host] = true;
                    cells.add(next);
                }
            }
        }
        // A pocket that was changed may have been put into another since.
        for (int i = 1; i < hosts.length; i++) {
            changed[find(hosts, i)] |= changed[i];
        }
        IntArrayList[] joined = new IntArrayList[hosts.length];
        for (int cell : cells) {
            int host = find(hosts, at[cell]);
            if (changed[host]) {
                if (joined[host] == null) {
                    joined[host] = new IntArrayList();
                }
                joined[host].add(cell);
            }
        }
        List<CellBox> result = new ArrayList<>();
        for (int i = 1; i < hosts.length; i++) {
            if (hosts[i] == i) {
                // The others keep the box they had, or they would look like new ones.
                result.add(joined[i] == null ? breached.get(i - 1) : boxAround(joined[i]));
            }
        }
        return result;
    }

    private static int find(int[] hosts, int pocket) {
        while (hosts[pocket] != pocket) {
            pocket = hosts[pocket];
        }
        return pocket;
    }

    /** These blocks of the ship in a box with a block to spare on every side. */
    private CellBox boxAround(IntList cells) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (int cell : cells) {
            minX = Math.min(minX, solid.x(cell));
            minY = Math.min(minY, solid.y(cell));
            minZ = Math.min(minZ, solid.z(cell));
            maxX = Math.max(maxX, solid.x(cell));
            maxY = Math.max(maxY, solid.y(cell));
            maxZ = Math.max(maxZ, solid.z(cell));
        }
        CellBox box = new CellBox(minX - 1, minY - 1, minZ - 1, maxX - minX + 3, maxY - minY + 3, maxZ - minZ + 3);
        for (int cell : cells) {
            box.set(solid.x(cell), solid.y(cell), solid.z(cell));
        }
        return box;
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

    private interface Place {
        boolean has(int x, int y, int z);
    }

    /**
     * Whether a block is right next to the sea, with nothing in between. If it is a solid one, this is about what would be
     * there if it were broken. From above the sea would have to rise first, so that doesn't count.
     */
    private boolean isOpenToSea(int cell, Place outside) {
        boolean broken = solid.cells.get(cell);
        for (int i = 0; i < SIDES.length; i++) {
            int x = solid.x(cell) + SIDES[i][0];
            int y = solid.y(cell) + SIDES[i][1];
            int z = solid.z(cell) + SIDES[i][2];
            if (SIDES[i][1] > 0 || !outside.has(x, y, z)) {
                continue;
            }
            int next = solid.contains(x, y, z) ? solid.index(x, y, z) : -1;
            boolean shut = broken ? next >= 0 && hull.isClosed(next, SIDE_AXES[i])
                    : next >= 0 ? hull.isShut(cell, next, SIDE_AXES[i]) : hull.isClosed(cell, SIDE_AXES[i]);
            if (!shut) {
                return true;
            }
        }
        return false;
    }

    private Found describe(CellBox space, int[] spaceAt, int[] beforeAt, CellBox outside, boolean breached) {
        BitSet fluid = new BitSet();
        BitSet shell = new BitSet();
        IntArrayList openings = new IntArrayList();
        IntArrayList fromSea = new IntArrayList();
        for (int cell = space.cells.nextSetBit(0); cell >= 0; cell = space.cells.nextSetBit(cell + 1)) {
            int x = space.x(cell);
            int y = space.y(cell);
            int z = space.z(cell);
            int here = solid.index(x, y, z);
            if (hull.fluid.get(here)) {
                fluid.set(cell);
            }
            if (beforeAt[here] == 0 && wasOutside(x, y, z) && !hull.fluid.get(here)) {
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
                    // Until the next survey a block that has just been broken is as wet or dry as it is taken to be now.
                    if (inBox && (hull.seeThrough.get(next) || solid.cells.get(next) && !isOpenToSea(next, outside::get))) {
                        shell.set(space.index(nextX, nextY, nextZ));
                    }
                } else if (!inBox || !hull.isShut(here, next, SIDE_AXES[i])) {
                    // Where the two fit together the sea neither gets in nor shows, so that isn't a part of the shell.
                    openings.add((x - space.minX) * 2 + 1 + side[0]);
                    openings.add((y - space.minY) * 2 + 1 + side[1]);
                    openings.add((z - space.minZ) * 2 + 1 + side[2]);
                }
            }
        }
        return new Found(space, fluid, shell, openings.toIntArray(), breached, fromSea);
    }
}
