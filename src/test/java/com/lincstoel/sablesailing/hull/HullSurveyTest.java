package com.lincstoel.sablesailing.hull;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lincstoel.sablesailing.hull.HullSurvey.Found;
import java.util.List;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;

/** Surveys of small hulls: the outside runs from 1 to the given size along each axis, with the floor at y 1. */
class HullSurveyTest {
    private static CellBox tub(int sizeX, int sizeY, int sizeZ) {
        CellBox hull = new CellBox(0, 0, 0, sizeX + 2, sizeY + 4, sizeZ + 2);
        for (int x = 1; x <= sizeX; x++) {
            for (int y = 1; y <= sizeY; y++) {
                for (int z = 1; z <= sizeZ; z++) {
                    if (x == 1 || x == sizeX || z == 1 || z == sizeZ || y == 1) {
                        hull.set(x, y, z);
                    }
                }
            }
        }
        return hull;
    }

    private static CellBox deckOver(CellBox hull, int sizeX, int y, int sizeZ) {
        for (int x = 1; x <= sizeX; x++) {
            for (int z = 1; z <= sizeZ; z++) {
                hull.set(x, y, z);
            }
        }
        return hull;
    }

    private static void clear(CellBox hull, int x, int y, int z) {
        hull.cells.clear(hull.index(x, y, z));
    }

    private static List<Found> survey(CellBox hull, List<Found> before) {
        return survey(new HullShape(hull), before);
    }

    private static List<Found> survey(HullShape hull, List<Found> before) {
        return HullSurvey.survey(hull, before.stream().map(Found::space).toList());
    }

    /** Swaps a block for one that is only closed along some axes. */
    private static HullShape with(CellBox hull, int x, int y, int z, int axes) {
        clear(hull, x, y, z);
        HullShape shape = new HullShape(hull);
        shape.close(hull.index(x, y, z), axes);
        return shape;
    }

    private static int size(Found found) {
        return found.space().cells.cardinality();
    }

    private static int openings(Found found) {
        return found.openings().length / 3;
    }

    @Test
    void openHullHoldsAirUpToItsRim() {
        List<Found> found = survey(tub(5, 4, 6), List.of());
        assertEquals(1, found.size());
        assertEquals(3 * 3 * 4, size(found.getFirst()));
        assertEquals(3 * 4, openings(found.getFirst()));
        assertEquals(3 * 3 * 4, found.getFirst().added().size());
    }

    @Test
    void openingsAreLevelWithTheRim() {
        Found found = survey(tub(5, 4, 5), List.of()).getFirst();
        IntStream.range(0, openings(found)).forEach(i ->
                assertEquals(5, found.space().minY + found.openings()[i * 3 + 1] / 2.0));
    }

    @Test
    void flatDeckHoldsNothing() {
        assertTrue(survey(tub(5, 1, 5), List.of()).isEmpty());
    }

    @Test
    void sealedHoldHasNoOpenings() {
        List<Found> found = survey(deckOver(tub(5, 5, 5), 5, 5, 5), List.of());
        assertEquals(1, found.size());
        assertEquals(27, size(found.getFirst()));
        assertEquals(0, openings(found.getFirst()));
    }

    @Test
    void newHullWithPortholeHoldsAirUpToIt() {
        CellBox hull = tub(5, 5, 5);
        clear(hull, 1, 4, 3);
        List<Found> found = survey(hull, List.of());
        assertEquals(1, found.size());
        assertEquals(9 * 2, size(found.getFirst()));
    }

    /** As with a slab, or a trapdoor lying flat, in the side of a ship. */
    @Test
    void waterRunsOverFlatBlockInPorthole() {
        List<Found> before = survey(tub(5, 5, 5), List.of());
        List<Found> after = survey(with(tub(5, 5, 5), 1, 3, 3, HullShape.Y), before);
        assertTrue(after.getFirst().breached());
        assertEquals(9 + 1, openings(after.getFirst()));
    }

    @Test
    void uprightBlockClosesPorthole() {
        List<Found> before = survey(tub(5, 5, 5), List.of());
        List<Found> after = survey(with(tub(5, 5, 5), 1, 3, 3, HullShape.X), before);
        assertFalse(after.getFirst().breached());
        assertEquals(9, openings(after.getFirst()));
    }

    @Test
    void floorOfSlabsHoldsOutWater() {
        CellBox hull = tub(5, 4, 5);
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                clear(hull, x, 1, z);
            }
        }
        HullShape shape = new HullShape(hull);
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                shape.close(hull.index(x, 1, z), HullShape.Y);
            }
        }
        List<Found> found = survey(shape, List.of());
        // The slabs are cut off from the hold, and aren't a compartment of their own.
        assertEquals(1, found.size());
        assertEquals(27, size(found.getFirst()));
        assertEquals(9, openings(found.getFirst()));
    }

    @Test
    void carpetDoesNotBreachSealedHold() {
        CellBox hull = deckOver(tub(5, 5, 5), 5, 5, 5);
        List<Found> before = survey(hull, List.of());
        HullShape shape = new HullShape(hull);
        for (int x = 2; x <= 4; x++) {
            for (int z = 2; z <= 4; z++) {
                shape.close(hull.index(x, 2, z), HullShape.Y);
            }
        }
        List<Found> after = survey(shape, before);
        assertEquals(1, after.size());
        assertFalse(after.getFirst().breached());
        assertEquals(18, size(after.getFirst()));
    }

    @Test
    void bulkheadMakesTwoPockets() {
        CellBox hull = tub(7, 4, 5);
        for (int y = 1; y <= 4; y++) {
            for (int z = 1; z <= 5; z++) {
                hull.set(4, y, z);
            }
        }
        assertEquals(2, survey(hull, List.of()).size());
    }

    @Test
    void holedHullKeepsItsAirUntilItFloods() {
        CellBox hull = tub(5, 4, 5);
        List<Found> before = survey(hull, List.of());
        clear(hull, 3, 1, 3);
        List<Found> after = survey(hull, before);
        assertEquals(1, after.size());
        assertTrue(after.getFirst().breached());
        assertEquals(27, size(after.getFirst()));
        assertEquals(9 + 1, openings(after.getFirst()));
        // Once it has flooded the pocket is forgotten, and the hull can't hold any more air.
        assertTrue(survey(hull, List.of()).isEmpty());
    }

    @Test
    void patchedHullIsSoundAgain() {
        CellBox hull = tub(5, 4, 5);
        List<Found> before = survey(hull, List.of());
        clear(hull, 3, 1, 3);
        List<Found> holed = survey(hull, before);
        hull.set(3, 1, 3);
        Found patched = survey(hull, holed).getFirst();
        assertFalse(patched.breached());
        assertEquals(27, patched.shared()[0]);
        assertTrue(patched.added().isEmpty());
    }

    @Test
    void shutDoorSharesOutTheWater() {
        CellBox hull = deckOver(tub(7, 4, 3), 7, 4, 3);
        List<Found> before = survey(hull, List.of());
        assertEquals(10, size(before.getFirst()));
        hull.set(3, 2, 2);
        hull.set(3, 3, 2);
        List<Found> after = survey(hull, before);
        assertEquals(2, after.size());
        assertEquals(List.of(2, 6), after.stream().map(found -> found.shared()[0]).sorted().toList());
    }

    /** A door opened to a hold that is taking on water: both stay as they were until that one has filled up. */
    @Test
    void openedDoorToHoledHoldWaits() {
        CellBox hull = deckOver(tub(7, 4, 3), 7, 4, 3);
        hull.set(4, 2, 2);
        hull.set(4, 3, 2);
        List<Found> before = survey(hull, List.of());
        assertEquals(2, before.size());
        clear(hull, 2, 1, 2);
        clear(hull, 4, 2, 2);
        List<Found> after = survey(hull, before);
        assertEquals(2, after.size());
        assertTrue(after.stream().allMatch(Found::breached));
    }

    @Test
    void shipCutShortLosesThatEnd() {
        List<Found> before = survey(tub(9, 4, 5), List.of());
        List<Found> after = survey(tub(5, 4, 5), before);
        assertTrue(after.getFirst().breached());
        // Three rows inside what is left of the hull, and the one the end wall used to keep the sea out of.
        assertEquals((3 + 1) * 3 * 3, size(after.getFirst()));
    }
}
