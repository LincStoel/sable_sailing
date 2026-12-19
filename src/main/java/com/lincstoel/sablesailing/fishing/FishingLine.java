package com.lincstoel.sablesailing.fishing;

import net.minecraft.world.phys.Vec3;

/**
 * A fishing line seen from above. It holds the bobber no farther from the angler than its length, measured across the
 * water, and leaves how high the bobber floats to the water.
 */
public final class FishingLine {
    /** How much longer than its length a line stretches before it snaps, in blocks. */
    public static final double GIVE = 1.5;
    /** The shortest line, in blocks, so that a bobber dropped at the angler's feet still trails behind. */
    public static final double SHORTEST = 1;

    /** How far the bobber is from the angler, across the water. */
    public static double reach(Vec3 angler, Vec3 bobber) {
        return Math.hypot(bobber.x - angler.x, bobber.z - angler.z);
    }

    /** How far the bobber has to move, straight towards the angler, to be within the line's length again. */
    public static Vec3 pull(Vec3 angler, Vec3 bobber, double length) {
        double reach = reach(angler, bobber);
        if (reach <= length) {
            return Vec3.ZERO;
        }
        double share = (reach - length) / reach;
        return new Vec3((angler.x - bobber.x) * share, 0, (angler.z - bobber.z) * share);
    }

    /** The bobber's velocity without whatever of it would carry the bobber farther from the angler. */
    public static Vec3 hold(Vec3 velocity, Vec3 angler, Vec3 bobber) {
        double awayX = bobber.x - angler.x;
        double awayZ = bobber.z - angler.z;
        double reach = Math.hypot(awayX, awayZ);
        if (reach == 0) {
            return velocity;
        }
        double away = (velocity.x * awayX + velocity.z * awayZ) / reach;
        if (away <= 0) {
            return velocity;
        }
        return new Vec3(velocity.x - away * awayX / reach, velocity.y, velocity.z - away * awayZ / reach);
    }

    /** Whether the line has been stretched too far, as when the bobber is caught on something. */
    public static boolean snaps(Vec3 angler, Vec3 bobber, double length) {
        return reach(angler, bobber) > length + GIVE;
    }

    private FishingLine() {
    }
}
