package com.lincstoel.sablesailing.hull;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lincstoel.sablesailing.hull.Keel.Section;
import com.lincstoel.sablesailing.hull.Keel.Strip;
import java.util.List;
import org.junit.jupiter.api.Test;

/** Surveys of single layers of blocks, unless they say otherwise. */
class KeelTest {
    private static final double CLOSE = 1e-6;

    private static CellBox empty() {
        return new CellBox(-1, -1, -1, 40, 4, 40);
    }

    private static void fill(CellBox box, int x, int z, int sizeX, int sizeZ) {
        for (int i = x; i < x + sizeX; i++) {
            for (int j = z; j < z + sizeZ; j++) {
                box.set(i, 0, j);
            }
        }
    }

    private static List<Section> plate(int sizeX, int sizeZ) {
        CellBox box = empty();
        fill(box, 0, 0, sizeX, sizeZ);
        return Keel.survey(box);
    }

    private static double slide(List<Section> sections) {
        return sections.stream().flatMap(section -> section.strips().stream()).mapToDouble(Strip::slide).sum();
    }

    private static double grip(List<Section> sections) {
        return sections.stream().mapToDouble(Section::grip).sum();
    }

    @Test
    void plankHoldsAlongItsWholeLength() {
        List<Section> sections = plate(1, 9);
        assertEquals(9, sections.size());
        for (int i = 0; i < 9; i++) {
            Section section = sections.get(i);
            assertEquals(0.5, section.x(), CLOSE);
            assertEquals(0.5, section.y(), CLOSE);
            assertEquals(1, Math.abs(section.acrossX()), CLOSE);
            assertEquals(0, section.acrossZ(), CLOSE);
            assertEquals(1, section.grip(), CLOSE);
            assertEquals(1, section.width(), CLOSE);
        }
        assertEquals(40.5, sections.stream().mapToDouble(Section::z).sum(), CLOSE);
    }

    @Test
    void thicknessDoesNotMatterToALongKeel() {
        assertEquals(9, grip(plate(1, 9)), CLOSE);
        assertEquals(9, grip(plate(2, 9)), CLOSE);
        assertEquals(9, grip(plate(3, 9)), CLOSE);
        assertEquals(9, grip(plate(9, 3)), CLOSE);
    }

    @Test
    void stoutShapesHoldLessAndLess() {
        assertEquals(9, grip(plate(4, 9)), CLOSE);
        assertEquals(9 * 0.8, grip(plate(5, 9)), CLOSE);
        assertEquals(9 * 0.5, grip(plate(6, 9)), CLOSE);
        assertTrue(plate(9, 9).isEmpty());
        assertTrue(plate(1, 1).isEmpty());
    }

    @Test
    void hollowHullCountsAsFull() {
        CellBox hollow = empty();
        fill(hollow, 0, 0, 7, 1);
        fill(hollow, 0, 14, 7, 1);
        fill(hollow, 0, 0, 1, 15);
        fill(hollow, 6, 0, 1, 15);
        // Something in the hold that would be a fin by itself.
        fill(hollow, 3, 3, 1, 8);
        List<Section> full = plate(7, 15);
        List<Section> sections = Keel.survey(hollow);
        assertEquals(full.size(), sections.size());
        assertEquals(grip(full), grip(sections), CLOSE);
        // But only its blocks are dragged on, and not the air within.
        assertEquals(105.0, slide(full) / slide(sections) * hollow.cells.cardinality(), 5);
    }

    @Test
    void twinKeelsCountSeparately() {
        CellBox twin = empty();
        fill(twin, 0, 0, 1, 9);
        fill(twin, 4, 0, 1, 9);
        assertEquals(18, grip(Keel.survey(twin)), CLOSE);
    }

    @Test
    void diagonalKeelFacesDiagonally() {
        CellBox box = empty();
        for (int i = 0; i < 9; i++) {
            box.set(i, 0, i);
        }
        List<Section> sections = Keel.survey(box);
        assertTrue(grip(sections) > 12);
        for (Section section : sections) {
            assertEquals(0, section.acrossX() + section.acrossZ(), CLOSE);
            assertEquals(1, Math.hypot(section.acrossX(), section.acrossZ()), CLOSE);
        }
    }

    @Test
    void longShipIsCutIntoFewSections() {
        List<Section> sections = plate(4, 38);
        assertEquals(16, sections.size());
        assertEquals(38, grip(sections), CLOSE);
        assertEquals(19, sections.stream().mapToDouble(section -> section.z() * section.grip()).sum() / 38, 0.01);
    }

    @Test
    void layersCountSeparately() {
        CellBox box = empty();
        fill(box, 0, 0, 1, 9);
        for (int x = 0; x < 9; x++) {
            box.set(x, 1, 4);
        }
        List<Section> sections = Keel.survey(box);
        assertEquals(9, sections.stream().filter(section -> section.y() == 0.5 && Math.abs(section.acrossX()) > 0.99).count());
        assertEquals(9, sections.stream().filter(section -> section.y() == 1.5 && Math.abs(section.acrossZ()) > 0.99).count());
    }

    @Test
    void slenderShapesSlideLengthwise() {
        assertEquals(9, slide(plate(1, 9)), CLOSE);
        assertEquals(27, slide(plate(3, 9)), CLOSE);
        assertEquals(54 * 0.5, slide(plate(6, 9)), CLOSE);
        assertEquals(0, slide(plate(9, 9)), CLOSE);
    }

    /** Each within a strip that tells how far out its blocks go, so that a leaning hull isn't thought to be deeper than it is. */
    @Test
    void stripsReachTheirOutermostBlocks() {
        for (Section section : plate(5, 10)) {
            assertEquals(3, section.strips().size());
            Strip last = section.strips().getLast();
            assertEquals(2, last.offset() + last.reach(), CLOSE);
            Strip first = section.strips().getFirst();
            assertEquals(-2, first.offset() - first.reach(), CLOSE);
        }
        List<Strip> single = plate(1, 9).getFirst().strips();
        assertEquals(1, single.size());
        Strip only = single.getFirst();
        assertEquals(0, only.offset(), CLOSE);
        assertEquals(0, only.reach(), CLOSE);
        assertEquals(0, only.run(), CLOSE);
        assertEquals(1, only.slide(), CLOSE);
        assertEquals(1, only.size());
    }

    /** Sable leaves out blocks with others all around. */
    @Test
    void slidesByWhatSableDragsOn() {
        CellBox solid = new CellBox(-1, -1, -1, 5, 5, 11);
        for (int x = 0; x < 3; x++) {
            for (int y = 0; y < 3; y++) {
                for (int z = 0; z < 9; z++) {
                    solid.set(x, y, z);
                }
            }
        }
        assertEquals(3 * 3 * 9 - 7, slide(Keel.survey(solid)), CLOSE);
        assertEquals(3 * 3 * 9 - 7, Keel.survey(solid).stream().flatMap(section -> section.strips().stream())
                .mapToInt(Strip::size).sum());
    }

    @Test
    void nothingHoldsNothing() {
        assertTrue(Keel.survey(empty()).isEmpty());
    }
}
