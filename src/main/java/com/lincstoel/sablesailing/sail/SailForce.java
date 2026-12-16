package com.lincstoel.sablesailing.sail;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The wind's push on a set sail.
 *
 * <p>Every face of cloth is pushed straight back by however much of the wind blows directly at it, as felt aboard the
 * moving ship. So a sail square to the wind is pushed hardest, one edge-on isn't pushed at all, and one at an angle is
 * pushed across the wind, whichever side the wind is on. It grows in step with the wind's speed, like Sable's own drag.
 */
final class SailForce {
    /**
     * A block of cloth.
     *
     * @param faces one bit for each side (by {@link Direction#get3DDataValue}) that the wind can blow on
     */
    record Cloth(double x, double y, double z, int faces) {
        static Cloth of(BlockPos pos, BlockState state, Predicate<BlockPos> isCloth) {
            Axis flat = SailBlocks.flatAxis(state);
            int faces = 0;
            for (Direction side : Direction.values()) {
                if ((flat == null || flat == side.getAxis()) && !isCloth.test(pos.relative(side))) {
                    faces |= 1 << side.get3DDataValue();
                }
            }
            return new Cloth(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, faces);
        }

        private double push(Axis axis, double wind) {
            // Wind blowing towards positive x lands on the side facing negative x.
            Direction struck = Direction.get(wind > 0 ? AxisDirection.NEGATIVE : AxisDirection.POSITIVE, axis);
            return (faces & 1 << struck.get3DDataValue()) == 0 ? 0 : wind;
        }
    }

    /** The total push and turn, in the ship's own space, and the point the push acts through. */
    record Push(Vector3d force, Vector3d torque, Vector3d center) {
    }

    /** @param strength the push on a block of cloth for each block per second of wind */
    static Push compute(ServerSubLevel ship, RigidBodyHandle body, BlockPos anchor, List<Cloth> sail, Vector3dc wind,
            double strength) {
        Pose3d pose = ship.logicalPose();
        Vector3dc centerOfMass = ship.getMassTracker().getCenterOfMass();
        Vector3d localWind = pose.transformNormalInverse(new Vector3d(wind));
        Vector3d velocity = pose.transformNormalInverse(body.getLinearVelocity(new Vector3d()));
        Vector3d spin = pose.transformNormalInverse(body.getAngularVelocity(new Vector3d()));

        Vector3d force = new Vector3d();
        Vector3d torque = new Vector3d();
        Vector3d center = new Vector3d();
        double totalStrength = 0;
        Vector3d arm = new Vector3d();
        Vector3d felt = new Vector3d();
        Vector3d push = new Vector3d();
        for (Cloth cloth : sail) {
            arm.set(anchor.getX() + cloth.x, anchor.getY() + cloth.y, anchor.getZ() + cloth.z).sub(centerOfMass);
            spin.cross(arm, felt).add(velocity);
            localWind.sub(felt, felt);
            push.set(cloth.push(Axis.X, felt.x), cloth.push(Axis.Y, felt.y), cloth.push(Axis.Z, felt.z)).mul(strength);
            force.add(push);
            double size = push.length();
            center.fma(size, arm);
            totalStrength += size;
            torque.add(arm.cross(push, felt));
        }
        if (totalStrength > 0) {
            center.div(totalStrength);
        }
        center.add(centerOfMass);
        // Thinner air high up, or in another dimension, pushes less.
        double pressure = DimensionPhysicsData.getAirPressure(ship.getLevel(),
                pose.transformPosition(new Vector3d(center)));
        return new Push(force.mul(pressure), torque.mul(pressure), center);
    }

    private SailForce() {
    }
}
