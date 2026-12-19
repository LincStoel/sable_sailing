package com.lincstoel.sablesailing.statue;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EquipmentSlot;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * A pose worked out into where each part of the figure is, set down so that its lowest point rests on the platform, or
 * sunk into it by as much as the pose says.
 *
 * <p>Three spaces are used. The model space of {@link StatueModel}, in pixels. The platform's space, in blocks, with its
 * origin in the middle of the platform's top, y standing out from the face it is placed on, and +z the platform's
 * front. And the block's own space, from 0 to 1 across the block the platform is in.
 */
public final class FigureRig {
    /** Where the figure's feet are in model space when it stands straight, which is the platform's top. */
    public static final float FEET = 24;
    /** Half the width of the platform, and its thickness, in pixels. */
    public static final float PLATFORM_HALF_WIDTH = 7;
    public static final float PLATFORM_THICKNESS = 1;
    /** How close to the platform a corner must be to count as touching it, in pixels. */
    private static final float TOUCHING = 0.05f;

    private final StatueModel model;
    private final float yaw;
    private final Matrix4f[] bones;
    private final boolean touchesBase;
    /** How far it is sunk into the platform, and how far it could be, in pixels. */
    private final float sink;
    private final float maxSink;
    /** From its lowest point to its highest, in pixels. */
    private final float height;

    private FigureRig(FigurePose pose) {
        model = pose.model();
        yaw = pose.yaw();
        List<StatueModel.Bone> list = model.bones();
        bones = new Matrix4f[list.size()];
        for (StatueModel.Bone bone : list) {
            Matrix4f matrix = bone.isRoot() ? new Matrix4f() : new Matrix4f(bones[bone.parent()]);
            Vector3fc pivot = bone.pivot();
            matrix.translate(pivot).rotate(pose.rotation(bone)).translate(-pivot.x(), -pivot.y(), -pivot.z());
            bones[bone.index()] = matrix;
        }
        // Set it down on the platform: y points down, so the lowest corner is the one with the greatest y.
        float lowest = Float.NEGATIVE_INFINITY;
        float highest = Float.POSITIVE_INFINITY;
        for (StatueModel.Bone bone : list) {
            for (StatueModel.Cube cube : bone.cubes()) {
                for (Vector3f corner : corners(bone, cube)) {
                    lowest = Math.max(lowest, corner.y);
                    highest = Math.min(highest, corner.y);
                }
            }
        }
        // Into the platform as far as asked, keeping a pixel of the figure above it.
        height = lowest - highest;
        maxSink = Math.max(0, (float) Math.floor(height - 1));
        sink = Math.min(pose.sink(), maxSink);
        Matrix4f drop = new Matrix4f().translation(0, FEET - lowest + sink, 0);
        for (int i = 0; i < bones.length; i++) {
            bones[i] = new Matrix4f(drop).mul(bones[i]);
        }
        touchesBase = findTouching();
    }

    public static FigureRig solve(FigurePose pose) {
        return new FigureRig(pose);
    }

    public StatueModel model() {
        return model;
    }

    /** Takes a point on the bone from where it is when standing straight to where it is in this pose. */
    public Matrix4fc bone(StatueModel.Bone bone) {
        return bones[bone.index()];
    }

    /** Takes a point in a box's own space to where it is in this pose. */
    public Matrix4f cube(StatueModel.Bone bone, StatueModel.Cube cube) {
        return new Matrix4f(bone(bone)).mul(cube.rest());
    }

    /**
     * Where a part of a vanilla model is in this pose, as {@link StatueModel#attachment} names it, or null if the
     * model has no such part.
     */
    @Nullable
    public Matrix4f attachment(String name) {
        StatueModel.Attachment attachment = model.attachment(name);
        return attachment == null ? null : new Matrix4f(bone(attachment.bone())).mul(attachment.rest());
    }

    public float yaw() {
        return yaw;
    }

    /** How many pixels the figure is sunk into its platform. */
    public float sink() {
        return sink;
    }

    /** How tall the figure stands from its lowest point to its highest, in pixels, before it is sunk. */
    public float height() {
        return height;
    }

    /** The furthest this pose can be sunk: all but a pixel of its height. */
    public float maxSink() {
        return maxSink;
    }

    /** Whether some part of the figure rests on the platform, or passes into it, rather than past its edge. */
    public boolean touchesBase() {
        return touchesBase;
    }

    /** The eight corners of a box, in model space. */
    public List<Vector3f> corners(StatueModel.Bone bone, StatueModel.Cube cube) {
        Matrix4f matrix = cube(bone, cube);
        List<Vector3f> corners = new ArrayList<>(8);
        for (int i = 0; i < 8; i++) {
            corners.add(matrix.transformPosition(cube.corner(i)));
        }
        return corners;
    }

    /** Where a bone turns, in this pose. */
    public Vector3f pivot(StatueModel.Bone bone) {
        return bone(bone).transformPosition(new Vector3f(bone.pivot()));
    }

    // By the bone's name, as the model names it.

    public Matrix4fc bone(String bone) {
        return bone(model.bone(bone));
    }

    public Vector3f pivot(String bone) {
        return pivot(model.bone(bone));
    }

    /** The corners of all of a bone's boxes, in model space. */
    public List<Vector3f> corners(String name) {
        StatueModel.Bone bone = model.bone(name);
        List<Vector3f> corners = new ArrayList<>();
        for (StatueModel.Cube cube : bone.cubes()) {
            corners.addAll(corners(bone, cube));
        }
        return corners;
    }

    /**
     * Whether a part meets the platform's top within its square: where its box rests on the top, or where the box
     * passes through it, as a sunk figure's do.
     */
    private boolean findTouching() {
        Matrix4f toPlatform = modelToPlatform(yaw);
        for (StatueModel.Bone bone : model.bones()) {
            for (StatueModel.Cube cube : bone.cubes()) {
                List<Vector3f> corners = corners(bone, cube);
                List<Vector2f> contact = new ArrayList<>();
                for (Vector3f corner : corners) {
                    if (Math.abs(corner.y - FEET) <= TOUCHING) {
                        contact.add(onPlatform(toPlatform, corner));
                    }
                }
                for (int[] edge : StatueModel.Cube.EDGES) {
                    Vector3f a = corners.get(edge[0]);
                    Vector3f b = corners.get(edge[1]);
                    if ((a.y < FEET - TOUCHING && b.y > FEET + TOUCHING) || (b.y < FEET - TOUCHING && a.y > FEET + TOUCHING)) {
                        contact.add(onPlatform(toPlatform, new Vector3f(a).lerp(b, (FEET - a.y) / (b.y - a.y))));
                    }
                }
                if (!contact.isEmpty() && overlapsPlatform(contact)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static Vector2f onPlatform(Matrix4f toPlatform, Vector3f point) {
        Vector3f on = toPlatform.transformPosition(new Vector3f(point));
        return new Vector2f(on.x, on.z);
    }

    /**
     * Whether a part's corners resting on the platform's plane, which are one corner, an edge, or a face, overlap the
     * platform's square. Checked by separating axes: the square's own, and every line between two of the corners.
     */
    static boolean overlapsPlatform(List<Vector2f> contact) {
        float half = PLATFORM_HALF_WIDTH / 16 + 1e-4f;
        List<Vector2f> axes = new ArrayList<>(List.of(new Vector2f(1, 0), new Vector2f(0, 1)));
        for (int i = 0; i < contact.size(); i++) {
            for (int j = i + 1; j < contact.size(); j++) {
                Vector2f along = new Vector2f(contact.get(j)).sub(contact.get(i));
                if (along.lengthSquared() > 1e-10f) {
                    axes.add(new Vector2f(-along.y, along.x).normalize());
                }
            }
        }
        for (Vector2f axis : axes) {
            float min = Float.POSITIVE_INFINITY;
            float max = Float.NEGATIVE_INFINITY;
            for (Vector2f point : contact) {
                float along = point.dot(axis);
                min = Math.min(min, along);
                max = Math.max(max, along);
            }
            float reach = half * (Math.abs(axis.x) + Math.abs(axis.y));
            if (min > reach || max < -reach) {
                return false;
            }
        }
        return true;
    }

    /** Which of the slots that {@code wanted} accepts is worn closest to a point in model space. */
    @Nullable
    public EquipmentSlot nearestSlot(Vector3fc point, Predicate<EquipmentSlot> wanted) {
        EquipmentSlot nearest = null;
        float best = Float.POSITIVE_INFINITY;
        for (StatueModel.Anchor anchor : model.anchors()) {
            if (wanted.test(anchor.slot())) {
                float distance = bone(anchor.bone()).transformPosition(new Vector3f(anchor.point())).distanceSquared(point);
                if (distance < best) {
                    best = distance;
                    nearest = anchor.slot();
                }
            }
        }
        return nearest;
    }

    /** From model space to the platform's, for a figure turned {@code yaw} degrees on it. */
    public static Matrix4f modelToPlatform(float yaw) {
        return entityToPlatform(yaw).scale(1 / 16f);
    }

    /**
     * From the space vanilla draws an entity's model in, where parts are placed in pixels but drawn in blocks, to the
     * platform's.
     */
    public static Matrix4f entityToPlatform(float yaw) {
        return new Matrix4f().rotationY(yaw * Mth.DEG_TO_RAD).scale(1, -1, -1).translate(0, -FEET / 16, 0);
    }

    /**
     * From the platform's space to its block's, for a figure standing out from {@code facing}. On a floor or ceiling
     * the platform's front faces south; on a wall it faces up.
     */
    public static Matrix4f platformToBlock(Direction facing) {
        Vector3f up = new Vector3f(facing.getStepX(), facing.getStepY(), facing.getStepZ());
        Vector3f front = facing.getAxis().isVertical() ? new Vector3f(0, 0, 1) : new Vector3f(0, 1, 0);
        Vector3f right = up.cross(front, new Vector3f());
        return new Matrix4f().translation(0.5f, 0.5f, 0.5f).mul(new Matrix4f().set(new Matrix3f(right, up, front)))
                .translate(0, -0.5f + PLATFORM_THICKNESS / 16, 0);
    }

    /**
     * The yaw that turns a figure to face a placer looking along {@code look}: toward them on a floor or ceiling,
     * rounded to 45 degrees like an armor stand, and up on a wall.
     */
    public static float placedYaw(Direction facing, Vector3fc look) {
        if (!facing.getAxis().isVertical()) {
            return 0;
        }
        Vector3f towardPlacer = platformToBlock(facing).invert().transformDirection(new Vector3f(look).negate());
        float yaw = (float) Math.toDegrees(Math.atan2(towardPlacer.x, towardPlacer.z));
        return Mth.wrapDegrees(Math.round(yaw / 45) * 45f);
    }
}
