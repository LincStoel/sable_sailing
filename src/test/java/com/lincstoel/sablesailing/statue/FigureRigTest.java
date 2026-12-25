package com.lincstoel.sablesailing.statue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Random;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Quaternionf;
import org.joml.Matrix4f;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.junit.jupiter.api.Test;

/** Where a posed figure's parts end up, and whether it still stands on its platform. */
class FigureRigTest {
    private static final float CLOSE = 1e-3f;

    private static float lowest(FigureRig rig) {
        float lowest = Float.NEGATIVE_INFINITY;
        for (StatueModel.Bone bone : rig.model().bones()) {
            for (StatueModel.Cube cube : bone.cubes()) {
                for (Vector3f corner : rig.corners(bone, cube)) {
                    lowest = Math.max(lowest, corner.y);
                }
            }
        }
        return lowest;
    }

    @Test
    void standingStraightStandsOnThePlatform() {
        FigureRig rig = FigureRig.solve(FigurePose.standing());
        assertTrue(rig.touchesBase());
        assertEquals(FigureRig.FEET, lowest(rig), CLOSE);
        // The head is 32 pixels up.
        assertEquals(FigureRig.FEET - 32, rig.bone("head").transformPosition(new Vector3f(0, -8, 0)).y, CLOSE);
    }

    @Test
    void sinkingSetsTheFigureDownIntoThePlatform() {
        FigurePose pose = FigurePose.standing();
        pose.setSink(20);
        FigureRig rig = FigureRig.solve(pose);
        assertEquals(20, rig.sink(), CLOSE);
        assertEquals(FigureRig.FEET + 20, lowest(rig), CLOSE);
        // A bust: only the head and shoulders stand above the platform.
        assertEquals(FigureRig.FEET - 12, rig.bone("head").transformPosition(new Vector3f(0, -8, 0)).y, CLOSE);
        assertTrue(rig.touchesBase());
    }

    @Test
    void sinkingKeepsAPixelOfTheFigureAbove() {
        FigurePose pose = FigurePose.standing();
        pose.setSink(FigurePose.MAX_SINK);
        FigureRig rig = FigureRig.solve(pose);
        assertEquals(32, rig.height(), CLOSE);
        assertEquals(31, rig.sink(), CLOSE);
        assertEquals(31, rig.maxSink(), CLOSE);
        pose.setSink(-5);
        assertEquals(0, pose.sink());
    }

    /** Leaning so far that its feet swing out past the edge, it still has a base where its body passes into it. */
    @Test
    void aSunkFigureTouchesWhereItPassesIntoThePlatform() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", 45, 0, 0);
        assertFalse(FigureRig.solve(pose).touchesBase());
        pose.setSink(12);
        assertTrue(FigureRig.solve(pose).touchesBase());
    }

    @Test
    void sinkingIsSavedAndSentWithThePose() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("head", 10, 20, 0);
        pose.setSink(7);
        assertEquals(pose, FigurePose.load(pose.save()));
        io.netty.buffer.ByteBuf buffer = io.netty.buffer.Unpooled.buffer();
        FigurePose.STREAM_CODEC.encode(buffer, pose);
        assertEquals(pose, FigurePose.STREAM_CODEC.decode(buffer));
        // A pose saved before sinking was added stands on its platform.
        net.minecraft.nbt.CompoundTag old = pose.save();
        old.remove("Sink");
        assertEquals(0, FigurePose.load(old).sink());
        // Standing straight again sets it back up.
        assertFalse(pose.straightened().sink() != 0);
    }

    @Test
    void anglesComeBackAsTheyWereSet() {
        Random random = new Random(1);
        for (int i = 0; i < 200; i++) {
            FigurePose pose = FigurePose.standing();
            // Within the range Euler angles are unique in: y short of a quarter turn either way.
            float x = random.nextFloat(-179, 179);
            float y = random.nextFloat(-85, 85);
            float z = random.nextFloat(-179, 179);
            pose.setAngles("head", x, y, z);
            FigurePose copy = FigurePose.standing();
            copy.setRotation("head", pose.rotation("head"));
            Vector3fc angles = copy.angles("head");
            assertEquals(x, angles.x(), 0.05f);
            assertEquals(y, angles.y(), 0.05f);
            assertEquals(z, angles.z(), 0.05f);
        }
    }

    /**
     * A figure leaning from the hips on straight legs: its feet swing out the other way, and when they are what reaches
     * lowest but past the platform's edge, it has nothing to stand on.
     */
    @Test
    void leaningOutPastTheEdgeLosesTheBase() {
        for (float lean : new float[] {45, -45}) {
            FigurePose pose = FigurePose.standing();
            pose.setAngles("hips", lean, 0, 0);
            assertFalse(FigureRig.solve(pose).touchesBase(), () -> "Leaning " + lean);
        }
        // Leaning a little, the feet tip onto an edge of their soles but stay on the platform.
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", 10, 0, 0);
        assertTrue(FigureRig.solve(pose).touchesBase());
    }

    /**
     * Sideways, the feet are side by side, so it takes more of a lean to lose the base: the Statue's Ponder scene leans
     * one 60 degrees to show it, after leaning one 20 degrees from a planted foot to show what's allowed.
     */
    @Test
    void leaningSidewaysFromTheHipsLosesTheBaseAtSixtyDegrees() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", 0, 0, 45);
        assertTrue(FigureRig.solve(pose).touchesBase());
        pose.setAngles("hips", 0, 0, 60);
        assertFalse(FigureRig.solve(pose).touchesBase());

        FigurePose planted = FigurePose.standing();
        planted.setAngles("hips", 0, 0, 20);
        planted.setAngles("left_leg", 0, 0, -20);
        planted.setAngles("right_arm", 0, 0, 40);
        planted.setAngles("left_arm", 0, 0, -40);
        assertTrue(FigureRig.solve(planted).touchesBase());
    }

    /** Lying back far enough, it rests on its elbow instead, which is on the platform. */
    @Test
    void lyingBackRestsOnAnElbow() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", 80, 0, 0);
        assertTrue(FigureRig.solve(pose).touchesBase());
    }

    /** The same lean, with the legs swung back under it, so that it leans from planted feet. */
    @Test
    void leaningFromPlantedFeetKeepsTheBase() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", -30, 0, 0);
        pose.setAngles("left_leg", 30, 0, 0);
        pose.setAngles("right_leg", 30, 0, 0);
        FigureRig rig = FigureRig.solve(pose);
        assertTrue(rig.touchesBase());
        // The feet stand flat, so all four corners of each sole touch.
        long touching = rig.corners("left_leg").stream().filter(c -> c.y > FigureRig.FEET - CLOSE).count();
        assertEquals(4, touching);
    }

    /** Any part may be what touches: here the head, standing on it upside down. */
    @Test
    void aHeadstandStandsOnTheHead() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", 180, 0, 0);
        FigureRig rig = FigureRig.solve(pose);
        assertTrue(rig.touchesBase());
        float headTop = rig.bone("head").transformPosition(new Vector3f(0, -8, 0)).y;
        assertEquals(FigureRig.FEET, headTop, CLOSE);
    }

    /** Kicking one leg up leaves the other standing. */
    @Test
    void oneFootIsEnough() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("right_leg", -90, 0, 0);
        FigureRig rig = FigureRig.solve(pose);
        assertTrue(rig.touchesBase());
        assertEquals(FigureRig.FEET, lowest(rig), CLOSE);
    }

    /** Turning the figure on the platform makes no difference to standing straight. */
    @Test
    void turningOnThePlatformStillStands() {
        for (int yaw = -180; yaw < 180; yaw += 15) {
            FigurePose pose = FigurePose.standing();
            pose.setYaw(yaw);
            assertTrue(FigureRig.solve(pose).touchesBase(), () -> "At " + pose.yaw());
        }
    }

    @Test
    void touchingIsTheOverlapOfTheContactWithThePlatform() {
        float edge = FigureRig.PLATFORM_HALF_WIDTH / 16;
        assertTrue(FigureRig.overlapsPlatform(List.of(new Vector2f(0, 0))));
        assertTrue(FigureRig.overlapsPlatform(List.of(new Vector2f(edge, edge))));
        assertFalse(FigureRig.overlapsPlatform(List.of(new Vector2f(edge + 0.01f, 0))));
        // An edge whose ends are both off the platform, crossing it.
        assertTrue(FigureRig.overlapsPlatform(List.of(new Vector2f(-1, 0), new Vector2f(1, 0))));
        // One that passes a corner by, though both ends are beside the platform rather than beyond it.
        assertFalse(FigureRig.overlapsPlatform(List.of(new Vector2f(edge + 0.05f, 2 * edge),
                new Vector2f(2 * edge, edge + 0.05f))));
    }

    @Test
    void onAFloorItStandsUpFromTheBottomOfTheBlock() {
        Matrix4f toBlock = FigureRig.platformToBlock(Direction.UP);
        assertEquals(new Vector3f(0.5f, 1 / 16f, 0.5f), toBlock.transformPosition(new Vector3f()));
        assertEquals(new Vector3f(0, 1, 0), toBlock.transformDirection(new Vector3f(0, 1, 0)));
        assertEquals(new Vector3f(0, 0, 1), toBlock.transformDirection(new Vector3f(0, 0, 1)));
    }

    /** On a wall, it stands straight out from the wall with its front turned up. */
    @Test
    void onAWallItStandsOutFromTheWall() {
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            Matrix4f toBlock = FigureRig.platformToBlock(facing);
            Vector3f up = toBlock.transformDirection(new Vector3f(0, 1, 0));
            Vector3f front = toBlock.transformDirection(new Vector3f(0, 0, 1));
            assertTrue(up.distance(facing.getStepX(), facing.getStepY(), facing.getStepZ()) < CLOSE, facing::toString);
            assertTrue(front.distance(0, 1, 0) < CLOSE, facing::toString);
            assertEquals(1, toBlock.determinant(), CLOSE, "A turn, not a mirror image");
            // The platform lies against the wall it was placed on.
            Vector3f platform = toBlock.transformPosition(new Vector3f());
            Vector3f wall = new Vector3f(0.5f).sub(new Vector3f(facing.getStepX(), facing.getStepY(), facing.getStepZ())
                    .mul(0.5f - 1 / 16f));
            assertTrue(platform.distance(wall) < CLOSE, facing::toString);
        }
        assertEquals(1, FigureRig.platformToBlock(Direction.DOWN).determinant(), CLOSE);
    }

    @Test
    void placedOnAFloorItTurnsToFaceThePlacer() {
        // Looking north at it, it faces south, toward the placer: the platform's front.
        assertEquals(0, FigureRig.placedYaw(Direction.UP, new Vector3f(0, 0, -1)), CLOSE);
        // Looking east, it faces west.
        float yaw = FigureRig.placedYaw(Direction.UP, new Vector3f(1, 0, 0));
        Vector3f front = FigureRig.platformToBlock(Direction.UP).mul(new Matrix4f().rotationY((float) Math.toRadians(yaw)))
                .transformDirection(new Vector3f(0, 0, 1));
        assertTrue(front.distance(-1, 0, 0) < CLOSE, front::toString);
        // On a ceiling too.
        yaw = FigureRig.placedYaw(Direction.DOWN, new Vector3f(1, 0, 0));
        front = FigureRig.platformToBlock(Direction.DOWN).mul(new Matrix4f().rotationY((float) Math.toRadians(yaw)))
                .transformDirection(new Vector3f(0, 0, 1));
        assertTrue(front.distance(-1, 0, 0) < CLOSE, front::toString);
    }

    /** The figure's face is on its front, the way it faces on the platform. */
    @Test
    void theFaceIsOnTheFront() {
        Matrix4f toPlatform = FigureRig.modelToPlatform(0);
        // The face is the head's -z side in model space.
        Vector3f face = toPlatform.transformPosition(new Vector3f(0, -4, -4));
        Vector3f back = toPlatform.transformPosition(new Vector3f(0, -4, 4));
        assertTrue(face.z > back.z);
        // Its right hand is on its right: to the west, facing south.
        assertTrue(toPlatform.transformPosition(new Vector3f(-6, 10, 0)).x < 0);
    }

    @Test
    void outlinesFollowThePose() {
        FigureRig standing = FigureRig.solve(FigurePose.standing());
        VoxelShape[] up = FigureShapes.of(standing, Direction.UP);
        assertEquals(0, up[0].min(Direction.Axis.Y), CLOSE);
        assertEquals(1, up[0].max(Direction.Axis.Y), CLOSE);
        assertFalse(up[1].isEmpty());
        // Above the figure's head, 33 pixels up, nothing is left in the upper block.
        assertEquals(1, up[1].max(Direction.Axis.Y), CLOSE);

        // Crouched into a ball, it fits in the lower block alone.
        FigurePose ball = FigurePose.standing();
        ball.setAngles("hips", 90, 0, 0);
        ball.setAngles("left_leg", -90, 0, 0);
        ball.setAngles("right_leg", -90, 0, 0);
        VoxelShape[] crouched = FigureShapes.of(FigureRig.solve(ball), Direction.UP);
        assertTrue(crouched[1].max(Direction.Axis.Y) < up[1].max(Direction.Axis.Y) || crouched[1].isEmpty());
    }

    @Test
    void theNearestSlotIsTheOneWornWhereClicked() {
        FigureRig rig = FigureRig.solve(FigurePose.standing());
        assertEquals(EquipmentSlot.HEAD, rig.nearestSlot(new Vector3f(0, -5, -4), slot -> true));
        assertEquals(EquipmentSlot.FEET, rig.nearestSlot(new Vector3f(2, 23, -2), slot -> true));
        assertEquals(EquipmentSlot.MAINHAND, rig.nearestSlot(new Vector3f(-7, 11, 0),
                slot -> slot == EquipmentSlot.MAINHAND || slot == EquipmentSlot.OFFHAND));
        assertEquals(EquipmentSlot.OFFHAND, rig.nearestSlot(new Vector3f(0, -5, -4),
                slot -> slot == EquipmentSlot.OFFHAND));
    }

    @Test
    void posesAreSavedWhole() {
        FigurePose pose = FigurePose.standing();
        pose.setYaw(135);
        pose.setAngles("right_arm", -120, 15, 30);
        pose.setAngles("hips", 20, -5, 0);
        assertEquals(pose, FigurePose.load(pose.save()));
    }

    @Test
    void negativeZeroSurvivesSaving() {
        // NBT saves -0 as 0, which once made a pose differ from the one the client was sent.
        FigurePose pose = FigurePose.standing();
        pose.setYaw(-0f);
        pose.setRotation("head", new Quaternionf().rotationZYX(0, -0f, -0f));
        pose.setAngles("torso", -0f, -0f, -0f);
        assertEquals(pose, FigurePose.load(pose.save()));
        assertEquals(pose.hashCode(), FigurePose.load(pose.save()).hashCode());
    }
}
