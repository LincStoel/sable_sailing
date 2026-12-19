package com.lincstoel.sablesailing.sail;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.lincstoel.sablesailing.sail.SailForce.Cloth;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction.Axis;
import org.junit.jupiter.api.Test;

/** Which sides of a sail made of thick blocks, such as wool, catch the wind. */
class ClothTest {
    private static Set<BlockPos> box(int sizeX, int sizeY, int sizeZ) {
        Set<BlockPos> sail = new HashSet<>();
        BlockPos.betweenClosed(0, 0, 0, sizeX - 1, sizeY - 1, sizeZ - 1).forEach(pos -> sail.add(pos.immutable()));
        return sail;
    }

    private static void requireAll(Set<BlockPos> sail, Set<Axis> broad) {
        for (BlockPos pos : sail) {
            assertEquals(broad, Cloth.broadSides(pos, sail::contains), () -> "At " + pos);
        }
    }

    @Test
    void edgesOfASheetDoNotCount() {
        requireAll(box(1, 5, 5), EnumSet.of(Axis.X));
        requireAll(box(5, 4, 1), EnumSet.of(Axis.Z));
        requireAll(box(2, 5, 5), EnumSet.of(Axis.X));
    }

    /** One that bulges by a block, as players build them. */
    @Test
    void edgesOfAStaggeredSheetDoNotCount() {
        Set<BlockPos> sail = box(1, 5, 6);
        for (int y = 1; y < 4; y++) {
            for (int z = 1; z < 5; z++) {
                sail.remove(new BlockPos(0, y, z));
                sail.add(new BlockPos(1, y, z));
            }
        }
        requireAll(sail, EnumSet.of(Axis.X));
    }

    @Test
    void bothSidesOfACornerCount() {
        Set<BlockPos> sail = box(1, 5, 6);
        sail.addAll(box(6, 5, 1));
        assertEquals(EnumSet.of(Axis.X), Cloth.broadSides(new BlockPos(0, 2, 4), sail::contains));
        assertEquals(EnumSet.of(Axis.Z), Cloth.broadSides(new BlockPos(4, 2, 0), sail::contains));
        assertEquals(EnumSet.of(Axis.X, Axis.Z), Cloth.broadSides(new BlockPos(0, 2, 0), sail::contains));
    }

    /** A sheet set at 45 degrees, as a staircase of blocks along the diagonal. */
    private static Set<BlockPos> diagonal(int length, int height) {
        Set<BlockPos> sail = new HashSet<>();
        for (int i = 0; i < length; i++) {
            for (int y = 0; y < height; y++) {
                sail.add(new BlockPos(i, y, i));
                sail.add(new BlockPos(i + 1, y, i));
            }
        }
        return sail;
    }

    @Test
    void bothSidesOfADiagonalSheetCount() {
        requireAll(diagonal(12, 3), EnumSet.of(Axis.X, Axis.Z));
        requireAll(diagonal(12, 5), EnumSet.of(Axis.X, Axis.Z));
        requireAll(diagonal(12, 8), EnumSet.of(Axis.X, Axis.Z));
    }

    @Test
    void polesAndLumpsFaceSeveralWays() {
        requireAll(box(1, 5, 1), EnumSet.of(Axis.X, Axis.Z));
        requireAll(box(1, 1, 1), EnumSet.allOf(Axis.class));
        requireAll(box(3, 3, 3), EnumSet.allOf(Axis.class));
    }
}
