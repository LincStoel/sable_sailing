package com.lincstoel.sablesailing.statue;

import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.FloatTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Quaternionfc;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * How a figure stands: what it is carved as, which way it faces on its platform, how far it is sunk into the platform,
 * and how far each of its bones is turned. Angles are in degrees, turned about x, then y, then z, as a vanilla model
 * part is.
 */
public final class FigurePose {
    public static final StreamCodec<ByteBuf, FigurePose> STREAM_CODEC = StreamCodec.of(FigurePose::write, FigurePose::read);

    private final StatueModel model;
    /** About the platform's normal; 0 faces the figure the way the platform's own front faces. */
    private float yaw;
    /**
     * How many pixels the figure is set down into its platform, past resting on it, as for a bust. What goes below the
     * platform's top isn't drawn once it is placed.
     */
    private float sink;
    private final Vector3f[] angles;
    /** The furthest a figure can be sunk; {@link FigureRig} also keeps a pixel of the figure above the platform. */
    public static final float MAX_SINK = 64;

    private FigurePose(StatueModel model) {
        this.model = model;
        angles = new Vector3f[model.bones().size()];
        for (StatueModel.Bone bone : model.bones()) {
            angles[bone.index()] = new Vector3f(model.defaultAngles(bone));
        }
    }

    /** Standing straight: a player with its arms a little out, as an armor stand's are, and a cat or wolf sitting. */
    public static FigurePose standing(StatueModel model) {
        return new FigurePose(model);
    }

    public static FigurePose standing() {
        return standing(StatueModel.PLAYER);
    }

    public StatueModel model() {
        return model;
    }

    public List<StatueModel.Bone> bones() {
        return model.bones();
    }

    public FigurePose copy() {
        FigurePose copy = new FigurePose(model);
        copy.yaw = yaw;
        copy.sink = sink;
        for (int i = 0; i < angles.length; i++) {
            copy.angles[i].set(angles[i]);
        }
        return copy;
    }

    /** The same pose again, but standing straight on its platform; the way it faces is kept. */
    public FigurePose straightened() {
        FigurePose pose = standing(model);
        pose.yaw = yaw;
        return pose;
    }

    /** Whether every bone is as it is standing straight, whichever way it faces. */
    public boolean isStraight() {
        return straightened().equals(this);
    }

    public float yaw() {
        return yaw;
    }

    public void setYaw(float degrees) {
        yaw = wrap(degrees);
    }

    public float sink() {
        return sink;
    }

    public void setSink(float pixels) {
        sink = Float.isFinite(pixels) ? Mth.clamp(pixels, 0, MAX_SINK) + 0f : 0;
    }

    public Vector3fc angles(StatueModel.Bone bone) {
        return angles[index(bone)];
    }

    public void setAngles(StatueModel.Bone bone, float x, float y, float z) {
        angles[index(bone)].set(wrap(x), wrap(y), wrap(z));
    }

    private int index(StatueModel.Bone bone) {
        if (model.bones().get(bone.index()) != bone) {
            throw new IllegalArgumentException(bone.name() + " is not one of " + model + "'s bones");
        }
        return bone.index();
    }

    /** Between -180 and 180, and never -0, which NBT would save as 0 and so make a pose differ from its copy. */
    private static float wrap(float degrees) {
        return Mth.wrapDegrees(degrees) + 0f;
    }

    /** The bone's turn, in its parent's space. */
    public Quaternionf rotation(StatueModel.Bone bone) {
        Vector3fc a = angles(bone);
        return new Quaternionf().rotationZYX(a.z() * Mth.DEG_TO_RAD, a.y() * Mth.DEG_TO_RAD, a.x() * Mth.DEG_TO_RAD);
    }

    public void setRotation(StatueModel.Bone bone, Quaternionfc rotation) {
        // Through a matrix: JOML 1.10.5's Quaternionf.getEulerAnglesZYX gets the x angle wrong.
        Vector3f euler = new Matrix3f().set(new Quaternionf(rotation).normalize()).getEulerAnglesZYX(new Vector3f());
        setAngles(bone, euler.x * Mth.RAD_TO_DEG, euler.y * Mth.RAD_TO_DEG, euler.z * Mth.RAD_TO_DEG);
    }

    // By the bone's name, as the model names it.

    public Vector3fc angles(String bone) {
        return angles(model.bone(bone));
    }

    public void setAngles(String bone, float x, float y, float z) {
        setAngles(model.bone(bone), x, y, z);
    }

    public Quaternionf rotation(String bone) {
        return rotation(model.bone(bone));
    }

    public void setRotation(String bone, Quaternionfc rotation) {
        setRotation(model.bone(bone), rotation);
    }

    /** Puts one bone back as it is when standing straight. */
    public void straighten(StatueModel.Bone bone) {
        angles[index(bone)].set(model.defaultAngles(bone));
    }

    public boolean isFinite() {
        if (!Float.isFinite(yaw) || !Float.isFinite(sink)) {
            return false;
        }
        for (Vector3f a : angles) {
            if (!a.isFinite()) {
                return false;
            }
        }
        return true;
    }

    /** A bone's name as an NBT key: {@code right_arm} as {@code RightArm}. */
    private static String key(StatueModel.Bone bone) {
        StringBuilder key = new StringBuilder();
        for (String word : bone.name().split("_")) {
            key.append(Character.toUpperCase(word.charAt(0))).append(word, 1, word.length());
        }
        return key.toString();
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        if (model != StatueModel.PLAYER) {
            tag.putString("Model", model.getSerializedName());
        }
        tag.putFloat("Yaw", yaw);
        if (sink != 0) {
            tag.putFloat("Sink", sink);
        }
        for (StatueModel.Bone bone : model.bones()) {
            Vector3fc a = angles(bone);
            ListTag list = new ListTag();
            list.add(FloatTag.valueOf(a.x()));
            list.add(FloatTag.valueOf(a.y()));
            list.add(FloatTag.valueOf(a.z()));
            tag.put(key(bone), list);
        }
        return tag;
    }

    /** Reads a pose saved by {@link #save}; any bone missing from it stands straight. */
    public static FigurePose load(CompoundTag tag) {
        StatueModel model = StatueModel.PLAYER;
        if (tag.contains("Model", Tag.TAG_STRING)) {
            for (StatueModel candidate : StatueModel.values()) {
                if (candidate.getSerializedName().equals(tag.getString("Model"))) {
                    model = candidate;
                }
            }
        }
        FigurePose pose = standing(model);
        pose.setYaw(tag.getFloat("Yaw"));
        pose.setSink(tag.getFloat("Sink"));
        for (StatueModel.Bone bone : model.bones()) {
            if (tag.contains(key(bone), Tag.TAG_LIST)) {
                ListTag list = tag.getList(key(bone), Tag.TAG_FLOAT);
                pose.setAngles(bone, list.getFloat(0), list.getFloat(1), list.getFloat(2));
            }
        }
        return pose.isFinite() ? pose : standing(model);
    }

    private static void write(ByteBuf buf, FigurePose pose) {
        ByteBufCodecs.VAR_INT.encode(buf, pose.model.ordinal());
        buf.writeFloat(pose.yaw);
        buf.writeFloat(pose.sink);
        for (Vector3f a : pose.angles) {
            buf.writeFloat(a.x).writeFloat(a.y).writeFloat(a.z);
        }
    }

    private static FigurePose read(ByteBuf buf) {
        int model = ByteBufCodecs.VAR_INT.decode(buf);
        StatueModel[] models = StatueModel.values();
        if (model < 0 || model >= models.length) {
            throw new IllegalArgumentException("No statue model " + model);
        }
        FigurePose pose = new FigurePose(models[model]);
        pose.yaw = buf.readFloat() + 0f;
        pose.setSink(buf.readFloat());
        for (Vector3f a : pose.angles) {
            a.set(buf.readFloat() + 0f, buf.readFloat() + 0f, buf.readFloat() + 0f);
        }
        return pose;
    }

    @Override
    public boolean equals(Object other) {
        if (!(other instanceof FigurePose pose) || pose.model != model || pose.yaw != yaw || pose.sink != sink) {
            return false;
        }
        // By value rather than by Vector3f.equals, which tells -0 from 0.
        for (int i = 0; i < angles.length; i++) {
            Vector3f a = angles[i];
            Vector3f b = pose.angles[i];
            if (a.x != b.x || a.y != b.y || a.z != b.z) {
                return false;
            }
        }
        return true;
    }

    @Override
    public int hashCode() {
        int hash = 31 * (31 * model.hashCode() + Float.hashCode(yaw + 0f)) + Float.hashCode(sink + 0f);
        for (Vector3f a : angles) {
            hash = 31 * hash + Float.hashCode(a.x + 0f);
            hash = 31 * hash + Float.hashCode(a.y + 0f);
            hash = 31 * hash + Float.hashCode(a.z + 0f);
        }
        return hash;
    }
}
