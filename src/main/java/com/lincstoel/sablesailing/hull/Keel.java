package com.lincstoel.sablesailing.hull;

import it.unimi.dsi.fastutil.doubles.DoubleArrayList;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;

/**
 * Whatever about a ship's shape keeps it from slipping sideways and lets it slide lengthwise: its keel, its rudder, and the
 * hull itself if it is long and narrow. There is no telling bow from stern, so both ways along are the same.
 *
 * <p>The ship is taken one layer of blocks at a time, as it would look cut through level and seen from above. Each separate
 * piece of a layer holds its course by how much longer it is than it is wide, so it doesn't matter how thick a keel is as
 * long as it is longer still. Only its outline counts, so a hull is the same hollow or full.
 */
final class Keel {
    /** A piece this many times as long as it is wide holds its course as well as any. */
    private static final double SLENDER = 2;
    /** Less than this isn't worth the work. */
    private static final double LEAST_GRIP = 0.01;
    /** How many sections to cut a piece into at most. */
    private static final int MAX_SECTIONS = 16;
    /** How many strips to cut a section into at most. */
    private static final int MAX_STRIPS = 4;

    /**
     * A stretch of one piece, across its whole width.
     *
     * @param x the middle of it, on the ship
     * @param acrossX which way is across it. It is always level, and one block long.
     * @param width how far it goes that way
     * @param length how far it goes along the piece
     * @param grip how much it resists being pushed across, where a block's length of a slender piece is 1
     * @param strips the blocks in it that Sable drags on, from one side to the other
     */
    record Section(double x, double y, double z, double acrossX, double acrossZ, double width, double length, double grip,
            List<Strip> strips) {
    }

    /**
     * Part of a section, cut lengthwise. It leans so little that all of its blocks are about as deep in the water.
     *
     * @param offset how far across the section the middle of it is from the middle of the section
     * @param reach how far across its outermost blocks are from that
     * @param run how far along its outermost blocks are from the middle of the section
     * @param slide how many blocks' worth of Sable's drag its shape can ease when it moves along, all of it for a slender piece
     * @param blocks how far across and along each of its blocks is from the middle of the section, by turns
     */
    record Strip(double offset, double reach, double run, double slide, double[] blocks) {
        /** How many blocks it has. */
        int size() {
            return blocks.length / 2;
        }
    }

    /** @param solid the ship's blocks, with at least one empty block all the way around them */
    static List<Section> survey(CellBox solid) {
        List<Section> sections = new ArrayList<>();
        BitSet[] layers = new BitSet[solid.sizeY];
        for (int cell = solid.cells.nextSetBit(0); cell >= 0; cell = solid.cells.nextSetBit(cell + 1)) {
            int y = cell % solid.sizeY;
            if (layers[y] == null) {
                layers[y] = new BitSet(solid.sizeX * solid.sizeZ);
            }
            layers[y].set(cell / solid.sizeY);
        }
        for (int y = 0; y < layers.length; y++) {
            if (layers[y] != null) {
                surveyLayer(solid, solid.minY + y, layers[y], sections);
            }
        }
        return sections;
    }

    private static void surveyLayer(CellBox box, int y, BitSet blocks, List<Section> sections) {
        BitSet done = outside(box, blocks);
        for (int start = done.nextClearBit(0); start < box.sizeX * box.sizeZ; start = done.nextClearBit(start + 1)) {
            cutUp(box, y, piece(box, start, done), sections);
        }
    }

    /** Everywhere in a layer that can be got to from its edge. What is left is blocks, and whatever they close in. */
    private static BitSet outside(CellBox box, BitSet blocks) {
        BitSet outside = new BitSet(box.sizeX * box.sizeZ);
        IntArrayList next = new IntArrayList();
        outside.set(0);
        next.add(0);
        while (!next.isEmpty()) {
            int cell = next.popInt();
            int x = cell / box.sizeZ;
            int z = cell % box.sizeZ;
            for (int side = 0; side < 4; side++) {
                int besideX = x + (side == 0 ? 1 : side == 1 ? -1 : 0);
                int besideZ = z + (side == 2 ? 1 : side == 3 ? -1 : 0);
                int beside = besideX * box.sizeZ + besideZ;
                if (besideX >= 0 && besideX < box.sizeX && besideZ >= 0 && besideZ < box.sizeZ && !blocks.get(beside)
                        && !outside.get(beside)) {
                    outside.set(beside);
                    next.add(beside);
                }
            }
        }
        return outside;
    }

    /** Everything that a block hangs together with, corner to corner included. There is always some outside around it. */
    private static IntArrayList piece(CellBox box, int start, BitSet done) {
        IntArrayList piece = new IntArrayList();
        done.set(start);
        piece.add(start);
        for (int i = 0; i < piece.size(); i++) {
            int cell = piece.getInt(i);
            for (int x = -1; x <= 1; x++) {
                for (int z = -1; z <= 1; z++) {
                    int beside = cell + x * box.sizeZ + z;
                    if (!done.get(beside)) {
                        done.set(beside);
                        piece.add(beside);
                    }
                }
            }
        }
        return piece;
    }

    /** Whether Sable drags on a block. It leaves out those with others on every side. */
    private static boolean isDragged(CellBox box, int x, int y, int z) {
        return box.get(x, y, z) && !(box.get(x - 1, y, z) && box.get(x + 1, y, z) && box.get(x, y - 1, z)
                && box.get(x, y + 1, z) && box.get(x, y, z - 1) && box.get(x, y, z + 1));
    }

    /** @param blocks how far across and along each block is from the middle of the section, by turns */
    private static List<Strip> strips(DoubleArrayList blocks, double grip) {
        if (blocks.isEmpty()) {
            return List.of();
        }
        double left = Double.POSITIVE_INFINITY;
        double right = Double.NEGATIVE_INFINITY;
        for (int i = 0; i < blocks.size(); i += 2) {
            left = Math.min(left, blocks.getDouble(i));
            right = Math.max(right, blocks.getDouble(i));
        }
        int count = Math.clamp((int) Math.ceil((right - left + 1) / 2 - 1e-6), 1, MAX_STRIPS);
        double width = (right - left) / count;
        DoubleArrayList[] held = new DoubleArrayList[count];
        double[] run = new double[count];
        for (int i = 0; i < blocks.size(); i += 2) {
            int strip = width == 0 ? 0 : Math.clamp((int) ((blocks.getDouble(i) - left) / width), 0, count - 1);
            if (held[strip] == null) {
                held[strip] = new DoubleArrayList();
            }
            held[strip].add(blocks.getDouble(i));
            held[strip].add(blocks.getDouble(i + 1));
            run[strip] = Math.max(run[strip], Math.abs(blocks.getDouble(i + 1)));
        }
        List<Strip> strips = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            if (held[i] != null) {
                strips.add(new Strip(left + width * (i + 0.5), width / 2, run[i], grip * held[i].size() / 2,
                        held[i].toDoubleArray()));
            }
        }
        return strips;
    }

    private static void cutUp(CellBox box, int y, IntArrayList piece, List<Section> sections) {
        int count = piece.size();
        double middleX = 0;
        double middleZ = 0;
        for (int cell : piece) {
            middleX += (double) (cell / box.sizeZ) / count;
            middleZ += (double) (cell % box.sizeZ) / count;
        }
        // How far the blocks spread out from the middle each way. A block by itself has some spread, too.
        double spreadX = 1 / 12.0;
        double spreadZ = 1 / 12.0;
        double spreadXZ = 0;
        for (int cell : piece) {
            double x = cell / box.sizeZ - middleX;
            double z = cell % box.sizeZ - middleZ;
            spreadX += x * x / count;
            spreadZ += z * z / count;
            spreadXZ += x * z / count;
        }
        // The sides of the rectangle, at whatever angle, that has the same spread.
        double mean = (spreadX + spreadZ) / 2;
        double difference = Math.hypot((spreadX - spreadZ) / 2, spreadXZ);
        double length = Math.sqrt(12 * (mean + difference));
        double width = Math.sqrt(12 * (mean - difference));
        double grip = Math.min((length / width - 1) / (SLENDER - 1), 1);
        if (grip < LEAST_GRIP) {
            return;
        }
        double angle = Math.atan2(2 * spreadXZ, spreadX - spreadZ) / 2;
        double alongX = Math.cos(angle);
        double alongZ = Math.sin(angle);

        double back = 0;
        double front = 0;
        for (int cell : piece) {
            double along = (cell / box.sizeZ - middleX) * alongX + (cell % box.sizeZ - middleZ) * alongZ;
            back = Math.min(back, along);
            front = Math.max(front, along);
        }
        int parts = Math.clamp((int) Math.ceil(length - 1e-6), 1, MAX_SECTIONS);
        int[] blocks = new int[parts];
        double[] totalX = new double[parts];
        double[] totalZ = new double[parts];
        for (int cell : piece) {
            int x = cell / box.sizeZ;
            int z = cell % box.sizeZ;
            int part = part(x - middleX, z - middleZ, alongX, alongZ, back, front, parts);
            blocks[part]++;
            totalX[part] += x;
            totalZ[part] += z;
        }
        List<DoubleArrayList> dragged = new ArrayList<>();
        for (int part = 0; part < parts; part++) {
            dragged.add(new DoubleArrayList());
        }
        for (int cell : piece) {
            int x = cell / box.sizeZ;
            int z = cell % box.sizeZ;
            if (isDragged(box, box.minX + x, y, box.minZ + z)) {
                int part = part(x - middleX, z - middleZ, alongX, alongZ, back, front, parts);
                double fromX = x - totalX[part] / blocks[part];
                double fromZ = z - totalZ[part] / blocks[part];
                dragged.get(part).add(fromZ * alongX - fromX * alongZ);
                dragged.get(part).add(fromX * alongX + fromZ * alongZ);
            }
        }
        for (int part = 0; part < parts; part++) {
            if (blocks[part] > 0) {
                sections.add(new Section(box.minX + totalX[part] / blocks[part] + 0.5, y + 0.5,
                        box.minZ + totalZ[part] / blocks[part] + 0.5, -alongZ, alongX, width, length / parts,
                        grip * length * blocks[part] / count, strips(dragged.get(part), grip)));
            }
        }
    }

    /** Which section a block is in, by how far it is from the middle of the piece. */
    private static int part(double x, double z, double alongX, double alongZ, double back, double front, int parts) {
        double along = x * alongX + z * alongZ;
        return Math.clamp((int) ((along - back) / (front - back) * parts), 0, parts - 1);
    }

    private Keel() {
    }
}
