package com.lincstoel.sablesailing.hull;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lincstoel.sablesailing.hull.HullSurvey.Found;
import java.util.BitSet;
import java.util.List;
import java.util.stream.IntStream;
import net.minecraft.core.BlockPos;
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
        return survey(hull, before, null).pockets();
    }

    private static HullSurvey.Result survey(HullShape hull, List<Found> before, CellBox outside) {
        return HullSurvey.survey(hull, before.stream().map(Found::space).toList(), outside);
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
    void boxAroundOthersHoldsAllOfThem() {
        CellBox low = new CellBox(-3, 5, 0, 2, 2, 2);
        CellBox far = new CellBox(1200, -4, 7, 3, 1, 5);
        low.set(-3, 6, 1);
        far.set(1202, -4, 11);
        CellBox around = CellBox.around(List.of(low, far));
        around.add(low);
        around.add(far);
        assertEquals(new CellBox(-3, -4, 0, 1206, 11, 12).volume(), around.volume());
        assertTrue(around.get(-3, 6, 1) && around.get(1202, -4, 11));
        assertEquals(2, around.cells.cardinality());
        assertEquals(0, CellBox.around(List.of()).volume());
    }

    @Test
    void openHullHoldsAirUpToItsRim() {
        List<Found> found = survey(tub(5, 4, 6), List.of());
        assertEquals(1, found.size());
        assertEquals(3 * 3 * 4, size(found.getFirst()));
        assertEquals(3 * 4, openings(found.getFirst()));
        assertEquals(3 * 3 * 4, found.getFirst().fromSea().size());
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

    /** The halves of a block that a slab fills at each of its four sides. */
    private static int slab(int half) {
        int filled = 0;
        for (int end = 0; end < 2; end++) {
            for (int along = 0; along < 2; along++) {
                filled |= HullShape.quarter(HullShape.X, end, half, along) | HullShape.quarter(HullShape.Z, end, along, half);
            }
        }
        return filled;
    }

    /** A hull with a side two blocks thick, and a porthole through it with a slab in each of those. */
    private static HullShape slabsInPorthole(int outer, int inner) {
        CellBox hull = tub(6, 5, 5);
        for (int y = 2; y <= 5; y++) {
            for (int z = 2; z <= 4; z++) {
                hull.set(2, y, z);
            }
        }
        clear(hull, 1, 3, 3);
        clear(hull, 2, 3, 3);
        HullShape shape = new HullShape(hull);
        for (int x = 1; x <= 2; x++) {
            int cell = hull.index(x, 3, 3);
            shape.close(cell, HullShape.Y);
            shape.fill(cell, slab(x == 1 ? outer : inner));
            shape.seeThrough.set(cell);
        }
        return shape;
    }

    @Test
    void slabsThatFitTogetherKeepWaterOut() {
        for (int outer = 0; outer < 2; outer++) {
            List<Found> found = survey(slabsInPorthole(outer, 1 - outer), List.of());
            assertEquals(1, found.size());
            Found hold = found.getFirst();
            // What room there is over the inner slab is a part of the hold, and the outer one is out in the sea.
            assertEquals(3 * 3 * 4 + 1, size(hold));
            assertEquals(9, openings(hold));
            assertFalse(hold.shell().get(hold.space().index(1, 3, 3)));
        }
    }

    @Test
    void waterRunsPastSlabsOfTheSameHalf() {
        List<Found> before = survey(slabsInPorthole(0, 1), List.of());
        for (int half = 0; half < 2; half++) {
            HullShape leaky = slabsInPorthole(half, half);
            assertEquals(3 * 3, size(survey(leaky, List.of()).getFirst()));
            Found after = survey(leaky, before).getFirst();
            assertTrue(after.breached());
            assertEquals(9 + 1, openings(after));
        }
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
        assertEquals(27, size(patched));
        assertTrue(patched.fromSea().isEmpty());
    }

    @Test
    void shutDoorMakesTwoHolds() {
        CellBox hull = deckOver(tub(7, 4, 3), 7, 4, 3);
        List<Found> before = survey(hull, List.of());
        assertEquals(10, size(before.getFirst()));
        hull.set(3, 2, 2);
        hull.set(3, 3, 2);
        List<Found> after = survey(hull, before);
        assertEquals(2, after.size());
        assertEquals(List.of(2, 6), after.stream().map(HullSurveyTest::size).sorted().toList());
    }

    /** A door opened to a hold that is taking on water: they are one from then on, and the doorway is no way in for the sea. */
    @Test
    void openedDoorToHoledHoldJoinsThem() {
        CellBox hull = deckOver(tub(7, 4, 3), 7, 4, 3);
        hull.set(4, 2, 2);
        hull.set(4, 3, 2);
        HullSurvey.Result sound = survey(new HullShape(hull), List.of(), null);
        assertEquals(2, sound.pockets().size());
        clear(hull, 2, 1, 2);
        HullSurvey.Result holed = survey(new HullShape(hull), sound.pockets(), sound.outside());
        assertEquals(2, holed.pockets().size());
        clear(hull, 4, 2, 2);
        HullSurvey.Result open = survey(new HullShape(hull), holed.pockets(), holed.outside());
        assertEquals(1, open.pockets().size());
        Found joined = open.pockets().getFirst();
        assertTrue(joined.breached());
        assertEquals(4 + 4 + 1, size(joined));
        assertEquals(1, openings(joined));
        assertTrue(joined.fromSea().isEmpty());
        // It has to stay the same from one survey to the next, or it would look like a new one each time.
        assertEquals(joined.space(), survey(new HullShape(hull), open.pockets(), open.outside()).pockets().getFirst().space());
        // Shut again, they are two.
        hull.set(4, 2, 2);
        List<Found> shut = survey(new HullShape(hull), open.pockets(), open.outside()).pockets();
        assertEquals(List.of(4, 4), shut.stream().map(HullSurveyTest::size).toList());
        assertTrue(shut.getFirst().breached());
        assertFalse(shut.getLast().breached());
        assertEquals(0, openings(shut.getLast()));
    }

    @Test
    void openingsAreSavedAndLoaded() {
        AirPocket pocket = new AirPocket(survey(tub(5, 4, 6), List.of()).getFirst());
        AirPocket loaded = AirPocket.read(pocket.write(BlockPos.ZERO), BlockPos.ZERO);
        assertEquals(3 * 4 * 3, pocket.openings().length);
        assertArrayEquals(pocket.openings(), loaded.openings());
    }

    /** Neither a door nor anything else that was inside the hull has any of the sea in it. */
    @Test
    void spaceOpenedUpInsideIsDry() {
        CellBox hull = deckOver(tub(7, 4, 3), 7, 4, 3);
        clear(hull, 4, 2, 2);
        clear(hull, 4, 3, 2);
        HullShape shut = new HullShape(hull);
        shut.close(hull.index(4, 2, 2), HullShape.X);
        shut.close(hull.index(4, 3, 2), HullShape.X);
        HullSurvey.Result before = survey(shut, List.of(), null);
        assertEquals(2, before.pockets().size());
        Found after = survey(new HullShape(hull), before.pockets(), before.outside()).pockets().getFirst();
        assertEquals(10, size(after));
        assertTrue(after.fromSea().isEmpty());
    }

    @Test
    void spaceShutInFromOutsideHoldsTheSea() {
        CellBox hull = tub(5, 4, 5);
        clear(hull, 3, 1, 3);
        HullSurvey.Result holed = survey(new HullShape(hull), List.of(), null);
        assertTrue(holed.pockets().isEmpty());
        hull.set(3, 1, 3);
        Found patched = survey(new HullShape(hull), List.of(), holed.outside()).pockets().getFirst();
        assertEquals(27, patched.fromSea().size());
    }

    /** With a hole high up in its side, so that it stays breached but is dry for as long as that is above the sea. */
    @Test
    void blockBrokenInsideBreachedHullIsNoHole() {
        CellBox hull = tub(6, 6, 5);
        hull.set(3, 2, 3);
        HullSurvey.Result sound = survey(new HullShape(hull), List.of(), null);
        clear(hull, 1, 5, 3);
        HullSurvey.Result holed = survey(new HullShape(hull), sound.pockets(), sound.outside());
        assertTrue(holed.pockets().getFirst().breached());
        clear(hull, 3, 2, 3);
        Found after = survey(new HullShape(hull), holed.pockets(), holed.outside()).pockets().getFirst();
        assertEquals(size(holed.pockets().getFirst()) + 1, size(after));
        assertEquals(openings(holed.pockets().getFirst()), openings(after));
        assertTrue(after.fromSea().isEmpty());
    }

    @Test
    void poolIsNotAir() {
        HullShape hull = new HullShape(tub(5, 4, 5));
        hull.fluid.set(hull.solid.index(3, 2, 3));
        Found found = survey(hull, List.of()).getFirst();
        assertEquals(27, size(found));
        assertEquals(1, found.fluid().cardinality());
        assertEquals(26, new AirPocket(found).size());
    }

    @Test
    void waterStandsAsDeepAsItShould() {
        AirPocket pocket = new AirPocket(survey(tub(5, 4, 5), List.of()).getFirst());
        // The pocket's box has an empty layer at the bottom, and then there are 9 blocks in each.
        assertEquals(0, pocket.waterLevel(0));
        assertEquals(1.5, pocket.waterLevel(4.5), 1e-6);
        assertEquals(2, pocket.waterLevel(9), 1e-6);
        assertEquals(3, pocket.waterLevel(18), 1e-6);
        assertEquals(4, pocket.waterLevel(27), 1e-6);
    }

    @Test
    void shipCutShortLosesThatEnd() {
        List<Found> before = survey(tub(9, 4, 5), List.of());
        List<Found> after = survey(tub(5, 4, 5), before);
        // It has a wall at the new end, so it is as good as a ship that was built that short.
        assertEquals(1, after.size());
        assertFalse(after.getFirst().breached());
        assertEquals(3 * 3 * 3, size(after.getFirst()));
    }

    @Test
    void shipCutShortWithoutAnEndWallIsHoled() {
        List<Found> before = survey(tub(9, 4, 5), List.of());
        CellBox hull = tub(5, 4, 5);
        for (int y = 2; y <= 4; y++) {
            for (int z = 2; z <= 4; z++) {
                clear(hull, 5, y, z);
            }
        }
        List<Found> after = survey(hull, before);
        assertEquals(1, after.size());
        assertTrue(after.getFirst().breached());
        // The floor still reaches to where the end wall was.
        assertEquals(4 * 3 * 3, size(after.getFirst()));
    }

    /** What is left is an ordinary open hull, with no air where its sides used to be. */
    @Test
    void airGoesWithTheSidesTakenDown() {
        List<Found> before = survey(tub(5, 6, 6), List.of());
        CellBox cut = new CellBox(0, 0, 0, 7, 10, 8);
        for (int x = 1; x <= 5; x++) {
            for (int z = 1; z <= 6; z++) {
                for (int y = 1; y <= 3; y++) {
                    if (y == 1 || x == 1 || x == 5 || z == 1 || z == 6) {
                        cut.set(x, y, z);
                    }
                }
            }
        }
        List<Found> after = survey(cut, before);
        assertEquals(1, after.size());
        assertFalse(after.getFirst().breached());
        assertEquals(3 * 4 * 2, size(after.getFirst()));
    }

    @Test
    void nothingIsLeftOfHullTakenApart() {
        List<Found> before = survey(tub(7, 5, 7), List.of());
        CellBox beam = new CellBox(0, 0, 0, 9, 9, 9);
        for (int x = 1; x <= 7; x++) {
            beam.set(x, 1, 4);
        }
        assertTrue(survey(beam, before).isEmpty());
    }

    /** One side gone altogether is still a hole, however big. */
    @Test
    void hullMissingOneSideFloodsFirst() {
        List<Found> before = survey(tub(5, 4, 5), List.of());
        CellBox hull = tub(5, 4, 5);
        for (int y = 2; y <= 4; y++) {
            for (int z = 2; z <= 4; z++) {
                clear(hull, 1, y, z);
            }
        }
        List<Found> after = survey(hull, before);
        assertTrue(after.getFirst().breached());
        assertEquals(27, size(after.getFirst()));
    }

    /** So that the sea stays hidden right through it from when it is opened until the next survey. */
    @Test
    void shutHatchIsInTheShellOfBothHolds() {
        CellBox hull = deckOver(deckOver(tub(5, 7, 5), 5, 4, 5), 5, 7, 5);
        HullShape shape = with(hull, 3, 4, 3, HullShape.Y);
        shape.seeThrough.set(hull.index(3, 4, 3));
        List<Found> found = survey(shape, List.of());
        assertEquals(2, found.size());
        for (Found hold : found) {
            assertTrue(hold.shell().get(hold.space().index(3, 4, 3)));
        }
    }

    /** The same goes for solid blocks, but not for those that the sea would come in by. */
    @Test
    void shellHasSolidBlocksThatWouldBeDryIfBroken() {
        List<Found> found = survey(deckOver(deckOver(tub(5, 7, 5), 5, 4, 5), 5, 7, 5), List.of());
        assertEquals(2, found.size());
        for (Found hold : found) {
            assertTrue(hold.shell().get(hold.space().index(3, 4, 3)), "Deck between the holds");
            boolean upper = hold.space().get(3, 5, 3);
            int y = upper ? 5 : 2;
            assertFalse(hold.shell().get(hold.space().index(1, y, 3)), "Side of the ship");
            if (upper) {
                assertTrue(hold.shell().get(hold.space().index(3, 7, 3)), "Top deck");
            } else {
                assertFalse(hold.shell().get(hold.space().index(3, 1, 3)), "Keel");
            }
        }
    }

    /** What the shell takes to be dry has to be what the next survey finds, whether or not there is a hole already. */
    @Test
    void brokenBlocksAreAsDryAsTheShellSaid() {
        checkShell(false);
        checkShell(true);
    }

    private static void checkShell(boolean holed) {
        CellBox whole = deckOver(deckOver(tub(6, 7, 6), 6, 4, 6), 6, 7, 6);
        // Part of the keel and of one side are two blocks thick.
        whole.set(3, 2, 3);
        whole.set(2, 3, 4);
        HullSurvey.Result last = survey(new HullShape(whole), List.of(), null);
        if (holed) {
            clear(whole, 5, 1, 5);
            last = survey(new HullShape(whole), last.pockets(), last.outside());
            assertTrue(last.pockets().getFirst().breached());
        }
        List<Found> before = last.pockets();
        for (int cell = whole.cells.nextSetBit(0); cell >= 0; cell = whole.cells.nextSetBit(cell + 1)) {
            int x = whole.x(cell);
            int y = whole.y(cell);
            int z = whole.z(cell);
            boolean facesHold = before.stream().anyMatch(hold -> hold.space().get(x - 1, y, z)
                    || hold.space().get(x + 1, y, z) || hold.space().get(x, y - 1, z) || hold.space().get(x, y + 1, z)
                    || hold.space().get(x, y, z - 1) || hold.space().get(x, y, z + 1));
            if (!facesHold) {
                continue;
            }
            boolean inShell = before.stream().anyMatch(hold -> hold.space().contains(x, y, z)
                    && hold.shell().get(hold.space().index(x, y, z)));
            CellBox broken = new CellBox(0, 0, 0, whole.sizeX, whole.sizeY, whole.sizeZ,
                    (BitSet) whole.cells.clone());
            clear(broken, x, y, z);
            boolean dry = survey(new HullShape(broken), before, last.outside()).pockets().stream().anyMatch(hold -> hold.space().get(x, y, z));
            assertEquals(dry, inShell, x + " " + y + " " + z);
        }
    }
}
