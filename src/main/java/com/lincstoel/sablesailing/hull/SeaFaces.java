package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Vector3d;

/**
 * The sea standing in the openings of a hull, on the client. The game only draws the top of it, so without this a hole that
 * the pumps are keeping up with would look like a hole into thin air.
 */
final class SeaFaces {
    /** How many ticks the height of the sea is good for. */
    private static final int LOOK_TICKS = 10;
    /** How far outside the hull they are, so as not to be in the same place as the side of some block. */
    private static final double GAP = 0.02;

    /**
     * @param block the one inside the hull
     * @param side where the sea is from there
     */
    private record Face(BlockPos block, Direction side) {
        /** @param drop how far out of the hull to look */
        Vector3d middle(Pose3dc pose, double drop) {
            double out = 0.5 + drop;
            return pose.transformPosition(new Vector3d(block.getX() + 0.5 + side.getStepX() * out,
                    block.getY() + 0.5 + side.getStepY() * out, block.getZ() + 0.5 + side.getStepZ() * out));
        }
    }

    /**
     * @param sea how high that is in the world, or anything higher if the face is well under it
     * @param drop how much lower than the inside of the hull to draw it, for the floor around it can be of slabs
     */
    private record Wet(Face face, double sea, double drop) {
    }

    private final ShownPocket pocket;
    private int[] openings = new int[0];
    private List<Face> faces = List.of();
    private List<Wet> wet = List.of();
    private long lookAt;

    SeaFaces(ShownPocket pocket) {
        this.pocket = pocket;
    }

    /** Sees which openings are in or near the sea. */
    void tick(Level level, Pose3dc pose) {
        long now = level.getGameTime();
        if (openings != pocket.pocket().openings()) {
            openings = pocket.pocket().openings();
            faces = findFaces(pocket.pocket().space(), openings);
        } else if (now < lookAt && now >= lookAt - LOOK_TICKS) {
            return;
        }
        lookAt = now + LOOK_TICKS;
        Sea sea = new Sea(level);
        Map<BlockPos, Double> drops = findDrops(level);
        wet = new ArrayList<>();
        for (Face face : faces) {
            double height = sea.heightNear(face.middle(pose, 0));
            if (height != Double.NEGATIVE_INFINITY) {
                wet.add(new Wet(face, height, face.side == Direction.DOWN ? drops.get(face.block) : 0));
            }
        }
    }

    /** How far down the lowest side of each hole in the floor is, for the block inside above it. */
    private Map<BlockPos, Double> findDrops(Level level) {
        Set<BlockPos> holes = new HashSet<>();
        faces.stream().filter(face -> face.side == Direction.DOWN).forEach(face -> holes.add(face.block));
        Set<BlockPos> left = new HashSet<>(holes);
        Map<BlockPos, Double> drops = new HashMap<>();
        while (!left.isEmpty()) {
            // All of a bigger hole, or the sea in it would be in steps.
            List<BlockPos> hole = new ArrayList<>(List.of(left.iterator().next()));
            left.remove(hole.getFirst());
            double lowest = 1;
            for (int i = 0; i < hole.size(); i++) {
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockPos next = hole.get(i).relative(way);
                    if (left.remove(next)) {
                        hole.add(next);
                    } else if (!holes.contains(next)) {
                        VoxelShape side = level.getBlockState(next.below()).getCollisionShape(level, next.below());
                        lowest = side.isEmpty() ? lowest : Math.min(lowest, side.max(Direction.Axis.Y));
                    }
                }
            }
            for (BlockPos block : hole) {
                drops.put(block, 1 - lowest);
            }
        }
        return drops;
    }

    private static List<Face> findFaces(CellBox space, int[] openings) {
        List<Face> faces = new ArrayList<>();
        for (int i = 0; i < openings.length; i += 3) {
            // The middle of a face is on a whole block along one axis, with the inside on one side of it.
            Direction.Axis axis = openings[i] % 2 == 0 ? Direction.Axis.X
                    : openings[i + 1] % 2 == 0 ? Direction.Axis.Y : Direction.Axis.Z;
            BlockPos above = new BlockPos(space.minX + openings[i] / 2, space.minY + openings[i + 1] / 2,
                    space.minZ + openings[i + 2] / 2);
            BlockPos below = above.relative(axis, -1);
            if (space.get(above.getX(), above.getY(), above.getZ())) {
                faces.add(new Face(above, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.NEGATIVE)));
            } else if (space.get(below.getX(), below.getY(), below.getZ())) {
                faces.add(new Face(below, Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE)));
            }
        }
        return faces;
    }

    void draw(Pose3dc pose, float partialTick, WaterQuads quads) {
        for (Wet wet : wet) {
            Face face = wet.face;
            Direction side = face.side;
            double drop = pocket.up() == Direction.UP ? wet.drop : 0;
            double depth = wet.sea - face.middle(pose, drop).y;
            double inside = pocket.depthAt(face.block, partialTick);
            double plane = side.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 + GAP : -GAP - drop;
            if (pocket.up() != Direction.UP || side.getAxis() == Direction.Axis.Y) {
                // Water inside that covers an opening in the floor is all there is to see there.
                boolean covered = side == Direction.UP && pocket.up() == Direction.UP ? inside >= 1 : inside > 0;
                if (depth > 0 && !covered) {
                    add(quads, face, plane, 0, 1);
                }
                continue;
            }
            double bottom = Mth.clamp(inside, 0, 1);
            double top = Math.min(depth + 0.5, 1);
            if (top > bottom) {
                add(quads, face, plane, bottom, top);
            }
        }
    }

    private static void add(WaterQuads quads, Face face, double plane, double bottom, double top) {
        switch (face.side.getAxis()) {
            case X -> quads.add(face.block, false, plane, bottom, 0, 0, 1 - bottom, plane, bottom, 1, 1, 1 - bottom,
                    plane, top, 1, 1, 1 - top, plane, top, 0, 0, 1 - top);
            case Y -> quads.add(face.block, false, 0, plane, 0, 0, 0, 0, plane, 1, 0, 1, 1, plane, 1, 1, 1,
                    1, plane, 0, 1, 0);
            case Z -> quads.add(face.block, false, 0, bottom, plane, 0, 1 - bottom, 1, bottom, plane, 1, 1 - bottom,
                    1, top, plane, 1, 1 - top, 0, top, plane, 0, 1 - top);
        }
    }
}
