package com.lincstoel.sablesailing.hull;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.AABB;
import org.joml.Vector3dc;

/**
 * The room left in blocks at the sides of a pocket, such as in front of a shut door or on the steps of some stairs. Those
 * blocks aren't part of the pocket, as they close it off, but its water runs into them as far as it can.
 */
final class Nooks {
    private static final double CLOSE = 1e-4;

    /**
     * @param from the block of the pocket that it opens onto
     * @param side where it is from there
     * @param before what there is in that block
     * @param boxes what there is in the nook's own block
     */
    private record Nook(BlockPos from, Direction side, List<AABB> before, List<AABB> boxes) {
    }

    private final List<Nook> nooks = new ArrayList<>();

    /** Finds those beside some of a pocket's blocks, which are all in one layer. */
    Nooks(BlockGetter level, AirPocket pocket, List<BlockPos> layer) {
        for (BlockPos from : layer) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos pos = from.relative(side);
                if (pocket.isShell(pos) && !level.getBlockState(pos).isSolidRender(level, pos)) {
                    nooks.add(new Nook(from, side, boxes(level, from), boxes(level, pos)));
                }
            }
        }
    }

    private static List<AABB> boxes(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).toAabbs();
    }

    /** Draws the top of the water in them, if that is so high up their blocks. */
    void draw(double height, WaterQuads quads) {
        for (Nook nook : nooks) {
            Axis across = nook.side.getClockWise().getAxis();
            // What is in the way can be nearer in some places than in others, as in the corner of some stairs.
            List<Double> edges = new ArrayList<>(List.of(0.0, 1.0));
            for (AABB box : nook.boxes) {
                edges.add(Math.clamp(box.min(across), 0, 1));
                edges.add(Math.clamp(box.max(across), 0, 1));
            }
            edges.sort(null);
            for (int i = 1; i < edges.size(); i++) {
                double start = edges.get(i - 1);
                double end = edges.get(i);
                double middle = (start + end) / 2;
                if (end - start > CLOSE && room(nook.before, nook.side, across, middle, height) == 1) {
                    double room = room(nook.boxes, nook.side, across, middle, height);
                    if (room > CLOSE) {
                        draw(quads, nook, start, end, room, height);
                    }
                }
            }
        }
    }

    /** How far water gets into a block from the near side of it, at some place across and some height. */
    private static double room(List<AABB> boxes, Direction way, Axis across, double at, double height) {
        double room = 1;
        for (AABB box : boxes) {
            if (box.min(across) < at && at < box.max(across) && box.minY < height - CLOSE && box.maxY > height - CLOSE) {
                room = Math.min(room, way.getAxisDirection() == AxisDirection.POSITIVE ? box.min(way.getAxis())
                        : 1 - box.max(way.getAxis()));
            }
        }
        return Math.max(room, 0);
    }

    private static void draw(WaterQuads quads, Nook nook, double start, double end, double room, double height) {
        boolean positive = nook.side.getAxisDirection() == AxisDirection.POSITIVE;
        double near = positive ? 1 : -room;
        double far = positive ? 1 + room : 0;
        boolean alongX = nook.side.getAxis() == Axis.X;
        double west = alongX ? near : start;
        double east = alongX ? far : end;
        double north = alongX ? start : near;
        double south = alongX ? end : far;
        // The texture carries on from the block beside it, but has to stay within its own part of the atlas.
        double shift = positive ? -1 : 1;
        double u = alongX ? 0 : shift;
        double v = alongX ? shift : 0;
        quads.add(nook.from, false, west, height, north, north + u, west + v, west, height, south, south + u, west + v,
                east, height, south, south + u, east + v, east, height, north, north + u, east + v);
    }

    /** Whether there is nothing between a point and the side of its block that is that way. */
    static boolean isOpen(BlockGetter level, BlockPos block, Vector3dc pos, Direction way) {
        double x = pos.x() - block.getX();
        double y = pos.y() - block.getY();
        double z = pos.z() - block.getZ();
        double edge = way.getAxisDirection() == AxisDirection.POSITIVE ? 1 : 0;
        AABB path = new AABB(x, y, z, way.getAxis().choose(edge, x, x), way.getAxis().choose(y, edge, y),
                way.getAxis().choose(z, z, edge)).inflate(CLOSE);
        return boxes(level, block).stream().noneMatch(path::intersects);
    }
}
