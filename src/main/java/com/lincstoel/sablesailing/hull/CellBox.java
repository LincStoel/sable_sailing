package com.lincstoel.sablesailing.hull;

import java.util.BitSet;
import java.util.Collection;

/**
 * A box of blocks with one bit for each. The blocks of a column are next to each other, so a run of set bits within a
 * column is a run of blocks from bottom to top.
 */
final class CellBox {
    final int minX;
    final int minY;
    final int minZ;
    final int sizeX;
    final int sizeY;
    final int sizeZ;
    final BitSet cells;

    CellBox(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ) {
        this(minX, minY, minZ, sizeX, sizeY, sizeZ, new BitSet(sizeX * sizeY * sizeZ));
    }

    CellBox(int minX, int minY, int minZ, int sizeX, int sizeY, int sizeZ, BitSet cells) {
        this.minX = minX;
        this.minY = minY;
        this.minZ = minZ;
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.cells = cells;
    }

    /** An empty box that is just large enough for some others. */
    static CellBox around(Collection<CellBox> boxes) {
        int minX = Integer.MAX_VALUE;
        int minY = Integer.MAX_VALUE;
        int minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE;
        int maxY = Integer.MIN_VALUE;
        int maxZ = Integer.MIN_VALUE;
        for (CellBox box : boxes) {
            minX = Math.min(minX, box.minX);
            minY = Math.min(minY, box.minY);
            minZ = Math.min(minZ, box.minZ);
            maxX = Math.max(maxX, box.minX + box.sizeX);
            maxY = Math.max(maxY, box.minY + box.sizeY);
            maxZ = Math.max(maxZ, box.minZ + box.sizeZ);
        }
        return boxes.isEmpty() ? new CellBox(0, 0, 0, 0, 0, 0)
                : new CellBox(minX, minY, minZ, maxX - minX, maxY - minY, maxZ - minZ);
    }

    int volume() {
        return sizeX * sizeY * sizeZ;
    }

    int index(int x, int y, int z) {
        return ((x - minX) * sizeZ + z - minZ) * sizeY + y - minY;
    }

    int x(int index) {
        return index / (sizeY * sizeZ) + minX;
    }

    int y(int index) {
        return index % sizeY + minY;
    }

    int z(int index) {
        return index / sizeY % sizeZ + minZ;
    }

    boolean contains(int x, int y, int z) {
        return x >= minX && x < minX + sizeX && y >= minY && y < minY + sizeY && z >= minZ && z < minZ + sizeZ;
    }

    boolean get(int x, int y, int z) {
        return contains(x, y, z) && cells.get(index(x, y, z));
    }

    void set(int x, int y, int z) {
        cells.set(index(x, y, z));
    }

    /** Sets all the blocks of another box that are within this one. */
    void add(CellBox other) {
        for (int cell = other.cells.nextSetBit(0); cell >= 0; cell = other.cells.nextSetBit(cell + 1)) {
            int x = other.x(cell);
            int y = other.y(cell);
            int z = other.z(cell);
            if (contains(x, y, z)) {
                set(x, y, z);
            }
        }
    }

    /** How many of the blocks set here are also set in another box. */
    int countIn(CellBox other) {
        int count = 0;
        for (int cell = cells.nextSetBit(0); cell >= 0; cell = cells.nextSetBit(cell + 1)) {
            if (other.get(x(cell), y(cell), z(cell))) {
                count++;
            }
        }
        return count;
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CellBox box && minX == box.minX && minY == box.minY && minZ == box.minZ
                && sizeX == box.sizeX && sizeY == box.sizeY && sizeZ == box.sizeZ && cells.equals(box.cells);
    }

    @Override
    public int hashCode() {
        return cells.hashCode();
    }
}
