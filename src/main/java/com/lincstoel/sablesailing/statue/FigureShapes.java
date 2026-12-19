package com.lincstoel.sablesailing.statue;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** The shapes a statue's blocks are clicked by, and the platform it is stood on. */
public final class FigureShapes {
    private static final Map<Direction, VoxelShape> PLATFORMS = new EnumMap<>(Direction.class);
    /** Everything on the figure's side of the platform's top, which is all that is drawn of it. */
    private static final Map<Direction, AABB> ABOVE = new EnumMap<>(Direction.class);
    private static final Map<StatueModel, Map<Direction, VoxelShape[]>> STANDING = new EnumMap<>(StatueModel.class);

    static {
        for (Direction facing : Direction.values()) {
            PLATFORMS.put(facing, Shapes.create(platform(facing)));
            ABOVE.put(facing, bounds(List.of(new Vector3f(-8, 0, -8), new Vector3f(8, 8, 8)),
                    FigureRig.platformToBlock(facing)));
        }
        for (StatueModel model : StatueModel.values()) {
            FigureRig standing = FigureRig.solve(FigurePose.standing(model));
            Map<Direction, VoxelShape[]> shapes = new EnumMap<>(Direction.class);
            for (Direction facing : Direction.values()) {
                shapes.put(facing, of(standing, facing));
            }
            STANDING.put(model, shapes);
        }
    }

    /** What is solid of the statue: only its platform, as an armor stand can be walked through. */
    public static VoxelShape platform(Direction facing, int segment) {
        return segment == 0 ? PLATFORMS.get(facing) : Shapes.empty();
    }

    /** The outline of a figure standing straight, for when the block's entity can't be had. */
    public static VoxelShape standing(StatueModel model, Direction facing, int segment) {
        VoxelShape[] shapes = STANDING.get(model).get(facing);
        return segment < shapes.length ? shapes[segment] : Shapes.empty();
    }

    /**
     * The outline of a posed figure and its platform, one for each of its blocks from the platform's out. Each box is
     * bounded as it is turned, and cut off at the edges of the blocks and at the platform's top, below which a sunk
     * figure isn't drawn.
     */
    public static VoxelShape[] of(FigureRig rig, Direction facing) {
        Matrix4f toBlock = FigureRig.platformToBlock(facing).mul(FigureRig.modelToPlatform(rig.yaw()));
        VoxelShape[] shapes = new VoxelShape[rig.model().segments()];
        for (int i = 0; i < shapes.length; i++) {
            shapes[i] = i == 0 ? Shapes.create(platform(facing)) : Shapes.empty();
        }
        for (StatueModel.Bone bone : rig.model().bones()) {
            for (StatueModel.Cube cube : bone.cubes()) {
                AABB box = bounds(rig.corners(bone, cube), toBlock);
                AABB above = ABOVE.get(facing);
                if (!box.intersects(above)) {
                    continue;
                }
                box = box.intersect(above);
                for (int i = 0; i < shapes.length; i++) {
                    AABB cell = new AABB(0, 0, 0, 1, 1, 1).move(facing.getStepX() * i, facing.getStepY() * i,
                            facing.getStepZ() * i);
                    shapes[i] = add(shapes[i], box, cell, facing, -i);
                }
            }
        }
        for (int i = 0; i < shapes.length; i++) {
            shapes[i] = shapes[i].optimize();
        }
        return shapes;
    }

    private static AABB platform(Direction facing) {
        float half = FigureRig.PLATFORM_HALF_WIDTH / 16;
        Matrix4f toBlock = FigureRig.platformToBlock(facing);
        return bounds(List.of(new Vector3f(-half, -FigureRig.PLATFORM_THICKNESS / 16, -half), new Vector3f(half, 0, half)),
                toBlock);
    }

    private static AABB bounds(List<Vector3f> points, Matrix4f transform) {
        Vector3f min = new Vector3f(Float.POSITIVE_INFINITY);
        Vector3f max = new Vector3f(Float.NEGATIVE_INFINITY);
        Vector3f moved = new Vector3f();
        for (Vector3f point : points) {
            transform.transformPosition(point, moved);
            min.min(moved);
            max.max(moved);
        }
        return new AABB(min.x, min.y, min.z, max.x, max.y, max.z);
    }

    /** Adds the part of {@code box} inside {@code cell} to a block's shape, moved back by the cell's offset. */
    private static VoxelShape add(VoxelShape shape, AABB box, AABB cell, Direction offset, int steps) {
        if (!box.intersects(cell)) {
            return shape;
        }
        AABB inside = box.intersect(cell).move(offset.getStepX() * steps, offset.getStepY() * steps,
                offset.getStepZ() * steps);
        if (inside.getXsize() < 1e-3 || inside.getYsize() < 1e-3 || inside.getZsize() < 1e-3) {
            return shape;
        }
        return Shapes.or(shape, Shapes.create(inside));
    }

    private FigureShapes() {
    }
}
