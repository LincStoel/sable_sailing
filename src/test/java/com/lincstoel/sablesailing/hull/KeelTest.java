package com.lincstoel.sablesailing.hull;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.lincstoel.sablesailing.hull.Keel.Section;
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
        assertEquals(9 * 0.625, grip(plate(4, 9)), CLOSE);
        assertEquals(9 * 0.25, grip(plate(6, 9)), CLOSE);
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
        assertEquals(plate(7, 15), Keel.survey(hollow));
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
    void nothingHoldsNothing() {
        assertTrue(Keel.survey(empty()).isEmpty());
    }
}
