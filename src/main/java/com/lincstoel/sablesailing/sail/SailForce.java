package com.lincstoel.sablesailing.sail;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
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
 * <p>Only the broad sides of a sail catch the wind. Thin cloth tells which those are by itself, and for thick blocks such as
 * wool it goes by the shape of the sail around them. Their edges would otherwise drag a ship back on every course but downwind.
 *
 * <p>Every face of cloth is pushed straight back by however much of the wind blows directly at it, as felt aboard the
 * moving ship. So a sail square to the wind is pushed hardest, one edge-on isn't pushed at all, and one at an angle is
 * pushed across the wind, whichever side the wind is on. It grows in step with the wind's speed, like Sable's own drag.
 *
 * <p>How much the push tips the ship forward or over can be cut down, as if it acted lower than the sail. Ships here
 * keep full sail in winds a real crew would reef for, and Sable's drag holds them back so hard that they hardly outrun the
 * wind, so they would otherwise stand on their bows running before it. How much it turns the ship is left alone, as that is
 * what steers it.
 */
final class SailForce {
    /**
     * A block of cloth.
     *
     * @param faces one bit for each side (by {@link Direction#get3DDataValue}) that the wind can blow on
     */
    record Cloth(double x, double y, double z, int faces) {
        /** How far around a thick block to look for which way the sail is spread out. */
        private static final int REACH = 2;
        /**
         * How much a sail has to face along an axis for its sides that way to count, from 0 to 1, as the square of how much of
         * a step along it is straight out of the sail. Any less and it is only a sail that bulges a little, whose edges those are.
         */
        private static final double LEAST_FACING = 0.2;

        static Cloth of(BlockPos pos, BlockState state, Predicate<BlockPos> isCloth) {
            Axis flat = SailBlocks.flatAxis(state);
            Set<Axis> broad = flat == null ? broadSides(pos, isCloth) : EnumSet.of(flat);
            int faces = 0;
            for (Direction side : Direction.values()) {
                if (broad.contains(side.getAxis()) && !isCloth.test(pos.relative(side))) {
                    faces |= 1 << side.get3DDataValue();
                }
            }
            return new Cloth(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, faces);
        }

        /**
         * Which ways a sail faces at a block: the sides of it that look the way the sail is spread out the least, at whatever
         * angle that is. So a sail set across the diagonal faces two ways. A pole or a lump faces several.
         */
        static Set<Axis> broadSides(BlockPos pos, Predicate<BlockPos> isCloth) {
            int count = 0;
            long[] sum = new long[3];
            long[][] products = new long[3][3];
            int[] offset = new int[3];
            for (BlockPos near : BlockPos.betweenClosed(pos.offset(-REACH, -REACH, -REACH), pos.offset(REACH, REACH, REACH))) {
                if (isCloth.test(near)) {
                    count++;
                    offset[0] = near.getX() - pos.getX();
                    offset[1] = near.getY() - pos.getY();
                    offset[2] = near.getZ() - pos.getZ();
                    for (int i = 0; i < 3; i++) {
                        sum[i] += offset[i];
                        for (int j = 0; j < 3; j++) {
                            products[i][j] += (long) offset[i] * offset[j];
                        }
                    }
                }
            }
            // How far the cloth spreads out each way and together, times the count squared to keep to whole numbers.
            double[][] spread = new double[3][3];
            for (int i = 0; i < 3; i++) {
                for (int j = 0; j < 3; j++) {
                    spread[i][j] = count * products[i][j] - sum[i] * sum[j];
                }
            }
            double[][] ways = diagonalize(spread);
            double least = Math.min(spread[0][0], Math.min(spread[1][1], spread[2][2]));
            double close = 1e-9 * (spread[0][0] + spread[1][1] + spread[2][2]);
            // How much the sail faces along each axis.
            double[] facing = new double[3];
            for (int k = 0; k < 3; k++) {
                if (spread[k][k] <= 2 * least + close) {
                    for (int i = 0; i < 3; i++) {
                        facing[i] += ways[i][k] * ways[i][k];
                    }
                }
            }
            Set<Axis> broad = EnumSet.noneOf(Axis.class);
            for (Axis axis : Axis.values()) {
                if (facing[axis.ordinal()] >= LEAST_FACING) {
                    broad.add(axis);
                }
            }
            return broad;
        }

        /**
         * Turns a symmetric 3 by 3 matrix, in place, until nothing is left off its diagonal, by Jacobi's method.
         *
         * @return which way each of the new axes points, one to a column
         */
        private static double[][] diagonalize(double[][] m) {
            double[][] turn = {{1, 0, 0}, {0, 1, 0}, {0, 0, 1}};
            double size = Math.abs(m[0][0]) + Math.abs(m[1][1]) + Math.abs(m[2][2]);
            for (int sweep = 0; sweep < 16; sweep++) {
                double off = Math.abs(m[0][1]) + Math.abs(m[0][2]) + Math.abs(m[1][2]);
                if (off <= 1e-12 * size) {
                    break;
                }
                for (int p = 0; p < 2; p++) {
                    for (int q = p + 1; q < 3; q++) {
                        if (m[p][q] == 0) {
                            continue;
                        }
                        double theta = (m[q][q] - m[p][p]) / (2 * m[p][q]);
                        double t = (theta < 0 ? -1 : 1) / (Math.abs(theta) + Math.sqrt(theta * theta + 1));
                        double c = 1 / Math.sqrt(t * t + 1);
                        double s = t * c;
                        for (int k = 0; k < 3; k++) {
                            double kp = m[k][p];
                            double kq = m[k][q];
                            m[k][p] = c * kp - s * kq;
                            m[k][q] = s * kp + c * kq;
                        }
                        for (int k = 0; k < 3; k++) {
                            double pk = m[p][k];
                            double qk = m[q][k];
                            m[p][k] = c * pk - s * qk;
                            m[q][k] = s * pk + c * qk;
                        }
                        for (int k = 0; k < 3; k++) {
                            double kp = turn[k][p];
                            double kq = turn[k][q];
                            turn[k][p] = c * kp - s * kq;
                            turn[k][q] = s * kp + c * kq;
                        }
                    }
                }
            }
            return turn;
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

    /**
     * @param strength the push on a block of cloth for each block per second of wind
     * @param lever how much the push pitches and heels the ship, from 0 to 1: as if it acted that far up from the center of
     *              mass to the sail
     */
    static Push compute(ServerSubLevel ship, RigidBodyHandle body, BlockPos anchor, List<Cloth> sail, Vector3dc wind,
            double strength, double lever) {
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
            // Only up and down the ship: along it and across, the arm decides how much the push turns the ship.
            arm.y *= lever;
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
