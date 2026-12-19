package com.lincstoel.sablesailing.fishing;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

class FishingLineTest {
    private static final double CLOSE = 1e-9;
    private static final Vec3 ANGLER = new Vec3(0, 70, 0);

    private static void assertVec(Vec3 expected, Vec3 actual) {
        assertEquals(expected.x, actual.x, CLOSE, "x");
        assertEquals(expected.y, actual.y, CLOSE, "y");
        assertEquals(expected.z, actual.z, CLOSE, "z");
    }

    @Test
    void reachIsAcrossTheWaterOnly() {
        assertEquals(5, FishingLine.reach(ANGLER, new Vec3(3, 62, 4)), CLOSE);
    }

    @Test
    void slackLineLeavesBobberBe() {
        assertVec(Vec3.ZERO, FishingLine.pull(ANGLER, new Vec3(3, 62, 4), 6));
        assertVec(Vec3.ZERO, FishingLine.pull(ANGLER, new Vec3(3, 62, 4), 5));
    }

    @Test
    void tautLineDrawsBobberStraightBackToItsLength() {
        Vec3 bobber = new Vec3(6, 62, 8);
        Vec3 pull = FishingLine.pull(ANGLER, bobber, 5);
        assertVec(new Vec3(-3, 0, -4), pull);
        assertEquals(5, FishingLine.reach(ANGLER, bobber.add(pull)), CLOSE);
    }

    @Test
    void heightOfDeckDoesNotShortenLine() {
        Vec3 bobber = new Vec3(0, 50, 5);
        assertVec(Vec3.ZERO, FishingLine.pull(new Vec3(0, 70, 0), bobber, 5));
        assertVec(Vec3.ZERO, FishingLine.pull(new Vec3(0, 51, 0), bobber, 5));
    }

    @Test
    void holdTakesAwayOnlyWhatPullsOutward() {
        Vec3 bobber = new Vec3(0, 62, 5);
        // Straight out, with some bobbing.
        assertVec(new Vec3(0, -0.1, 0), FishingLine.hold(new Vec3(0, -0.1, 0.3), ANGLER, bobber));
        // Across the line is kept.
        assertVec(new Vec3(0.2, 0, 0), FishingLine.hold(new Vec3(0.2, 0, 0.3), ANGLER, bobber));
        // Towards the angler is kept.
        assertVec(new Vec3(0.2, 0, -0.3), FishingLine.hold(new Vec3(0.2, 0, -0.3), ANGLER, bobber));
    }

    @Test
    void holdLeavesBobberUnderAnglerAlone() {
        Vec3 velocity = new Vec3(0.1, -0.2, 0.3);
        assertVec(velocity, FishingLine.hold(velocity, ANGLER, new Vec3(0, 62, 0)));
    }

    @Test
    void lineGivesALittleBeforeSnapping() {
        assertFalse(FishingLine.snaps(ANGLER, new Vec3(0, 62, 10 + FishingLine.GIVE), 10));
        assertTrue(FishingLine.snaps(ANGLER, new Vec3(0, 62, 10 + FishingLine.GIVE + 0.01), 10));
    }
}
