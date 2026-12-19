package com.lincstoel.sablesailing.statue;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The mobs a statue can be carved as, switched between at a stonecutter. Each is the shape of the vanilla model, box for
 * box, as a skeleton of bones that turn about their own pivots and carry their children with them. Standing straight,
 * every box is where vanilla puts it; cats and wolves stand straight sitting down, as vanilla draws them sitting.
 *
 * <p>Positions are in a model's own space, in pixels: y points down, the figure faces -z, and the feet are at y 24.
 */
public enum StatueModel implements StringRepresentable {
    PLAYER(humanoid(Arms.PLAYER, 1.9f).worn(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET).holds(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND).armsOut()),
    CREEPER(creeper()),
    VILLAGER(villager()),
    SKELETON(humanoid(Arms.SKELETON, 2).worn(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET).holds(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND).armsOut()),
    ENDERMAN(enderman()),
    PILLAGER(pillager()),
    PIGLIN(humanoid(Arms.PIGLIN, 1.9f).worn(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET).holds(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND).armsOut()),
    CAT(cat()),
    WOLF(wolf());

    public static final Codec<StatueModel> CODEC = StringRepresentable.fromEnum(StatueModel::values);

    private final int segments;
    private final float scale;
    private final List<Bone> bones;
    private final Map<String, Bone> byName = new LinkedHashMap<>();
    private final Map<String, Vector3fc> defaultAngles;
    private final Set<EquipmentSlot> worn;
    private final Set<EquipmentSlot> held;
    private final List<Anchor> anchors;
    private final Map<String, Attachment> attachments;

    StatueModel(Builder builder) {
        segments = builder.segments;
        scale = builder.scale;
        // Drawn at the size vanilla draws the mob, which for some is smaller than its model.
        Matrix4f scaling = new Matrix4f().scaling(scale);
        List<Bone> bones = new ArrayList<>();
        for (Bone bone : builder.bones) {
            List<Cube> cubes = new ArrayList<>();
            for (Cube cube : bone.cubes()) {
                cubes.add(new Cube(cube.part(), new Matrix4f(scaling).mul(cube.rest()), cube.min(), cube.max(),
                        cube.grow()));
            }
            bones.add(new Bone(bone.name(), bone.index(), bone.parent(), new Vector3f(bone.pivot()).mul(scale),
                    List.copyOf(cubes)));
        }
        this.bones = List.copyOf(bones);
        for (Bone bone : this.bones) {
            byName.put(bone.name(), bone);
        }
        defaultAngles = Map.copyOf(builder.defaultAngles);
        worn = builder.worn.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(builder.worn));
        held = builder.held.isEmpty() ? Collections.emptySet() : Collections.unmodifiableSet(EnumSet.copyOf(builder.held));
        List<Anchor> anchors = new ArrayList<>();
        for (Builder.AnchorSpec spec : builder.anchors) {
            anchors.add(new Anchor(spec.slot(), bone(spec.bone()), new Vector3f(spec.point()).mul(scale)));
        }
        this.anchors = List.copyOf(anchors);
        // Where each vanilla part is, for equipment drawn on vanilla's own models: from the first box made from it,
        // unless given otherwise.
        Map<String, Attachment> attachments = new LinkedHashMap<>();
        for (Builder.AttachmentSpec spec : builder.attachments) {
            attachments.put(spec.name(), new Attachment(bone(spec.bone()), new Matrix4f(scaling).mul(spec.rest())));
        }
        for (Bone bone : bones) {
            for (Cube cube : bone.cubes()) {
                attachments.putIfAbsent(cube.part().split("/")[0], new Attachment(bone, cube.rest()));
            }
        }
        this.attachments = Map.copyOf(attachments);
    }

    /** How many blocks the statue takes up, standing out from the face it is placed on. */
    public int segments() {
        return segments;
    }

    /** How much smaller than its vanilla model the figure is, as vanilla draws a cat, a villager or an illager. */
    public float scale() {
        return scale;
    }

    /** Every bone, each after its parent. The first is the root, which turns the whole figure. */
    public List<Bone> bones() {
        return bones;
    }

    public Bone bone(String name) {
        Bone bone = byName.get(name);
        if (bone == null) {
            throw new IllegalArgumentException(this + " has no bone " + name);
        }
        return bone;
    }

    @Nullable
    public Bone findBone(String name) {
        return byName.get(name);
    }

    /** How a bone is turned when the statue stands straight, in degrees. */
    public Vector3fc defaultAngles(Bone bone) {
        return defaultAngles.getOrDefault(bone.name(), new Vector3f());
    }

    /** Whether it can wear something in an armor slot, which for a wolf is only wolf armor. */
    public boolean wears(EquipmentSlot slot, ItemStack stack) {
        if (!worn.contains(slot)) {
            return false;
        }
        return slot != EquipmentSlot.BODY
                || stack.getItem() instanceof AnimalArmorItem armor && armor.getBodyType() == AnimalArmorItem.BodyType.CANINE;
    }

    /** Whether it can hold something in a hand. */
    public boolean holds(EquipmentSlot slot) {
        return held.contains(slot);
    }

    public boolean hasHands() {
        return !held.isEmpty();
    }

    /** Where each kind of equipment is, to find which was clicked. */
    public List<Anchor> anchors() {
        return anchors;
    }

    /**
     * Where a part of a vanilla model is when the statue stands straight, and the bone it moves with: by the part's
     * name, and {@code right_hand}, {@code left_hand} and {@code crossed_arms} for where held items go.
     */
    @Nullable
    public Attachment attachment(String name) {
        return attachments.get(name);
    }

    public String descriptionId() {
        return this == PLAYER ? "block.sable_sailing.statue" : "item.sable_sailing.statue." + getSerializedName();
    }

    public Component displayName() {
        return Component.translatable(descriptionId());
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** A part of a figure that turns about its own pivot, carrying its children with it. */
    public record Bone(String name, int index, int parent, Vector3fc pivot, List<Cube> cubes) {
        public boolean isRoot() {
            return parent < 0;
        }

        public boolean hasCubes() {
            return !cubes.isEmpty();
        }
    }

    /**
     * A box of a bone: one of a vanilla part's, by the part's path, placed by {@code rest} as the part is when the
     * statue stands straight, and grown on every side by {@code grow} as vanilla grows it.
     */
    public record Cube(String part, Matrix4fc rest, Vector3fc min, Vector3fc max, float grow) {
        /** The twelve edges, as pairs of the corners {@link #corner} numbers. */
        public static final int[][] EDGES = {{0, 1}, {2, 3}, {4, 5}, {6, 7}, {0, 2}, {1, 3}, {4, 6}, {5, 7}, {0, 4},
                {1, 5}, {2, 6}, {3, 7}};

        /** One of the eight corners, in the part's own space, grown. */
        public Vector3f corner(int i) {
            return new Vector3f((i & 1) == 0 ? min.x() - grow : max.x() + grow,
                    (i & 2) == 0 ? min.y() - grow : max.y() + grow, (i & 4) == 0 ? min.z() - grow : max.z() + grow);
        }

        public Vector3f grownMin() {
            return new Vector3f(min).sub(grow, grow, grow);
        }

        public Vector3f grownMax() {
            return new Vector3f(max).add(grow, grow, grow);
        }
    }

    /** Where a kind of equipment is on the figure, standing straight. */
    public record Anchor(EquipmentSlot slot, Bone bone, Vector3fc point) {
    }

    /** Somewhere on the figure, standing straight, that moves with a bone. */
    public record Attachment(Bone bone, Matrix4fc rest) {
    }

    // --- The models ---

    /** A part placed where vanilla places it: moved, then turned about z, y and x, as a model part is. */
    private static Matrix4f at(float x, float y, float z) {
        return new Matrix4f().translation(x, y, z);
    }

    private static Matrix4f at(float x, float y, float z, float xRot, float yRot, float zRot) {
        return at(x, y, z).rotate(new Quaternionf().rotationZYX(zRot, yRot, xRot));
    }

    private enum Arms {
        PLAYER, SKELETON, PIGLIN
    }

    /** A player, skeleton or piglin: a body that bends at the waist above the hips, which hold the legs. */
    private static Builder humanoid(Arms arms, float legX) {
        boolean thin = arms == Arms.SKELETON;
        Builder builder = new Builder(2)
                .root("hips", 0, 12, 0)
                .bone("torso", "hips", 0, 12, 0).cube("body", at(0, 0, 0), -4, 0, -2, 4, 12, 2)
                .bone("head", "torso", 0, 0, 0);
        if (arms == Arms.PIGLIN) {
            builder.cube("head", at(0, 0, 0), -5, -8, -4, 5, 0, 4)
                    .cube("head", at(0, 0, 0), -2, -4, -5, 2, 0, -4)
                    .cube("head", at(0, 0, 0), 2, -2, -5, 3, 0, -4)
                    .cube("head", at(0, 0, 0), -3, -2, -5, -2, 0, -4)
                    .cube("head/right_ear", at(-4.5f, -6, 0, 0, 0, Mth.PI / 6), -1, 0, -2, 0, 5, 2)
                    .cube("head/left_ear", at(4.5f, -6, 0, 0, 0, -Mth.PI / 6), 0, 0, -2, 1, 5, 2);
        } else {
            builder.cube("head", at(0, 0, 0), -4, -8, -4, 4, 0, 4);
        }
        builder.bone("right_arm", "torso", -5, 2, 0)
                .cube("right_arm", at(-5, 2, 0), thin ? -1 : -3, -2, thin ? -1 : -2, 1, 10, thin ? 1 : 2)
                .bone("left_arm", "torso", 5, 2, 0)
                .cube("left_arm", at(5, 2, 0), -1, -2, thin ? -1 : -2, thin ? 1 : 3, 10, thin ? 1 : 2);
        legs(builder, legX, thin ? 1 : 2);
        // Held items in the hands: a skeleton's thin arms hold them a pixel further in, as vanilla's do.
        float in = thin ? 1 : 0;
        builder.attach("right_hand", "right_arm", at(-5 + in, 2, 0)).attach("left_hand", "left_arm", at(5 - in, 2, 0));
        humanoidAnchors(builder, -4, legX);
        return builder;
    }

    private static void legs(Builder builder, float x, float half) {
        builder.bone("right_leg", "hips", -x, 12, 0).cube("right_leg", at(-x, 12, 0), -half, 0, -half, half, 12, half)
                .bone("left_leg", "hips", x, 12, 0).cube("left_leg", at(x, 12, 0), -half, 0, -half, half, 12, half);
    }

    private static void humanoidAnchors(Builder builder, float headY, float legX) {
        builder.anchor(EquipmentSlot.HEAD, "head", 0, headY, 0)
                .anchor(EquipmentSlot.CHEST, "torso", 0, 5, 0)
                .anchor(EquipmentSlot.LEGS, "right_leg", -legX, 16, 0)
                .anchor(EquipmentSlot.LEGS, "left_leg", legX, 16, 0)
                .anchor(EquipmentSlot.FEET, "right_leg", -legX, 22, 0)
                .anchor(EquipmentSlot.FEET, "left_leg", legX, 22, 0)
                .anchor(EquipmentSlot.MAINHAND, "right_arm", -6, 10, 0)
                .anchor(EquipmentSlot.OFFHAND, "left_arm", 6, 10, 0);
    }

    /** How vanilla draws villagers and illagers: a little smaller than a player, so their taller heads fit. */
    private static final float ILLAGER_SCALE = 0.9375f;

    /** An illager's head, ten pixels tall, with its nose. */
    private static void illagerHead(Builder builder) {
        builder.bone("head", "torso", 0, 0, 0)
                .cube("head", at(0, 0, 0), -4, -10, -4, 4, 0, 4)
                .cube("head/nose", at(0, -2, 0), -1, -1, -6, 1, 3, -4);
    }

    private static Builder pillager() {
        Builder builder = new Builder(2).scale(ILLAGER_SCALE)
                .root("hips", 0, 12, 0)
                .bone("torso", "hips", 0, 12, 0).cube("body", at(0, 0, 0), -4, 0, -3, 4, 12, 3);
        illagerHead(builder);
        builder.bone("right_arm", "torso", -5, 2, 0).cube("right_arm", at(-5, 2, 0), -3, -2, -2, 1, 10, 2)
                .bone("left_arm", "torso", 5, 2, 0).cube("left_arm", at(5, 2, 0), -1, -2, -2, 3, 10, 2);
        legs(builder, 2, 2);
        return builder.worn(EquipmentSlot.HEAD).holds(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND).armsOut()
                // A helmet sits on top of its taller head rather than over its eyes.
                .attach("head", "head", at(0, -2, 0))
                .attach("right_hand", "right_arm", at(-5, 2, 0)).attach("left_hand", "left_arm", at(5, 2, 0))
                .anchor(EquipmentSlot.HEAD, "head", 0, -5, 0)
                .anchor(EquipmentSlot.MAINHAND, "right_arm", -6, 10, 0)
                .anchor(EquipmentSlot.OFFHAND, "left_arm", 6, 10, 0);
    }

    /** A villager in its robe, its arms crossed in one piece, holding one thing in front of them. */
    private static Builder villager() {
        Builder builder = new Builder(2).scale(ILLAGER_SCALE)
                .root("hips", 0, 12, 0)
                .bone("torso", "hips", 0, 12, 0).cube("body/jacket", at(0, 0, 0), -4, 0, -3, 4, 20, 3, 0.5f);
        illagerHead(builder);
        builder.bone("arms", "torso", 0, 3, -1)
                .cube("arms", at(0, 3, -1, -0.75f, 0, 0), -8, -2, -2, -4, 6, 2)
                .cube("arms", at(0, 3, -1, -0.75f, 0, 0), 4, -2, -2, 8, 6, 2)
                .cube("arms", at(0, 3, -1, -0.75f, 0, 0), -4, 2, -2, 4, 6, 2);
        legs(builder, 2, 2);
        // Where vanilla draws what a villager holds: in front of its arms, turned over.
        return builder.holds(EquipmentSlot.MAINHAND)
                .attach("crossed_arms", "arms", at(0, 6.4f, -6.4f, Mth.PI, 0, 0))
                .anchor(EquipmentSlot.MAINHAND, "arms", 0, 6, -4);
    }

    /** An enderman, three blocks tall, its long arms and legs two pixels thick. */
    private static Builder enderman() {
        return new Builder(3)
                .root("hips", 0, -2, 0)
                .bone("torso", "hips", 0, -2, 0).cube("body", at(0, -14, 0), -4, 0, -2, 4, 12, 2)
                .bone("head", "torso", 0, -13, 0).cube("head", at(0, -13, 0), -4, -8, -4, 4, 0, 4)
                .bone("right_arm", "torso", -5, -12, 0).cube("right_arm", at(-5, -12, 0), -1, -2, -1, 1, 28, 1)
                .bone("left_arm", "torso", 5, -12, 0).cube("left_arm", at(5, -12, 0), -1, -2, -1, 1, 28, 1)
                .bone("right_leg", "hips", -2, -5, 0).cube("right_leg", at(-2, -5, 0), -1, 0, -1, 1, 30, 1)
                .bone("left_leg", "hips", 2, -5, 0).cube("left_leg", at(2, -5, 0), -1, 0, -1, 1, 30, 1)
                .holds(EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND)
                // Held at the ends of its long, thin arms.
                .attach("right_hand", "right_arm", at(-4, 6, 0)).attach("left_hand", "left_arm", at(4, 6, 0))
                .anchor(EquipmentSlot.MAINHAND, "right_arm", -5, 14, 0)
                .anchor(EquipmentSlot.OFFHAND, "left_arm", 5, 14, 0);
    }

    private static Builder creeper() {
        return new Builder(2)
                .root("body", 0, 18, 0).cube("body", at(0, 6, 0), -4, 0, -2, 4, 12, 2)
                .bone("head", "body", 0, 6, 0).cube("head", at(0, 6, 0), -4, -8, -4, 4, 0, 4)
                .bone("right_hind_leg", "body", -2, 18, 4).cube("right_hind_leg", at(-2, 18, 4), -2, 0, -2, 2, 6, 2)
                .bone("left_hind_leg", "body", 2, 18, 4).cube("left_hind_leg", at(2, 18, 4), -2, 0, -2, 2, 6, 2)
                .bone("right_front_leg", "body", -2, 18, -4).cube("right_front_leg", at(-2, 18, -4), -2, 0, -2, 2, 6, 2)
                .bone("left_front_leg", "body", 2, 18, -4).cube("left_front_leg", at(2, 18, -4), -2, 0, -2, 2, 6, 2);
    }

    /** A cat sitting, as vanilla draws one told to sit, and at the size it draws one. */
    private static Builder cat() {
        float hind = -Mth.HALF_PI;
        float front = -0.15707964f;
        return new Builder(1).scale(0.8f)
                .root("body", 0, 19.3f, -0.8f).cube("body", at(0, 8, -5, Mth.PI / 4, 0, 0), -2, 3, -8, 2, 19, -2)
                .bone("head", "body", 0, 11.7f, -8)
                .cube("head", at(0, 11.7f, -8), -2.5f, -2, -3, 2.5f, 2, 2)
                .cube("head", at(0, 11.7f, -8), -1.5f, -0.001f, -4, 1.5f, 1.999f, -2)
                .cube("head", at(0, 11.7f, -8), -2, -3, 0, -1, -2, 2)
                .cube("head", at(0, 11.7f, -8), 1, -3, 0, 2, -2, 2)
                .bone("tail", "body", 0, 23, 6)
                .cube("tail1", at(0, 23, 6, 1.7278761f, 0, 0), -0.5f, 0, 0, 0.5f, 8, 1)
                .cube("tail2", at(0, 22, 13.2f, 2.670354f, 0, 0), -0.5f, 0, 0, 0.5f, 8, 1)
                .bone("right_front_leg", "body", -1.2f, 16.1f, -7)
                .cube("right_front_leg", at(-1.2f, 16.1f, -7, front, 0, 0), -1, 0, 0, 1, 10, 2)
                .bone("left_front_leg", "body", 1.2f, 16.1f, -7)
                .cube("left_front_leg", at(1.2f, 16.1f, -7, front, 0, 0), -1, 0, 0, 1, 10, 2)
                .bone("right_hind_leg", "body", -1.1f, 21, 1)
                .cube("right_hind_leg", at(-1.1f, 21, 1, hind, 0, 0), -1, 0, 1, 1, 6, 3)
                .bone("left_hind_leg", "body", 1.1f, 21, 1)
                .cube("left_hind_leg", at(1.1f, 21, 1, hind, 0, 0), -1, 0, 1, 1, 6, 3);
    }

    /** A wolf sitting, as vanilla draws a tame one told to sit, its tail held as a healthy one's is. */
    private static Builder wolf() {
        float hind = 4.712389f;
        float front = 5.811947f;
        return new Builder(1)
                .root("body", 0, 19, 1)
                .cube("body", at(0, 18, 0, Mth.PI / 4, 0, 0), -3, -2, -3, 3, 7, 3)
                .cube("upper_body", at(-1, 16, -3, 1.2566371f, 0, 0), -3, -3, -3, 5, 3, 4)
                .bone("head", "body", -1, 13.5f, -7)
                .cube("head/real_head", at(-1, 13.5f, -7), -2, -3, -2, 4, 3, 2)
                .cube("head/real_head", at(-1, 13.5f, -7), -2, -5, 0, 0, -3, 1)
                .cube("head/real_head", at(-1, 13.5f, -7), 2, -5, 0, 4, -3, 1)
                .cube("head/real_head", at(-1, 13.5f, -7), -0.5f, -0.001f, -5, 2.5f, 2.999f, -1)
                .bone("tail", "body", -1, 21, 6)
                .cube("tail/real_tail", at(-1, 21, 6, 1.7278761f, 0, 0), 0, 0, -1, 2, 8, 1)
                .bone("right_front_leg", "body", -2.49f, 17, -4)
                .cube("right_front_leg", at(-2.49f, 17, -4, front, 0, 0), 0, 0, -1, 2, 8, 1)
                .bone("left_front_leg", "body", 0.51f, 17, -4)
                .cube("left_front_leg", at(0.51f, 17, -4, front, 0, 0), 0, 0, -1, 2, 8, 1)
                .bone("right_hind_leg", "body", -2.5f, 22.7f, 2)
                .cube("right_hind_leg", at(-2.5f, 22.7f, 2, hind, 0, 0), 0, 0, -1, 2, 8, 1)
                .bone("left_hind_leg", "body", 0.5f, 22.7f, 2)
                .cube("left_hind_leg", at(0.5f, 22.7f, 2, hind, 0, 0), 0, 0, -1, 2, 8, 1)
                .worn(EquipmentSlot.BODY)
                .anchor(EquipmentSlot.BODY, "body", 0, 19, 1);
    }

    private static final class Builder {
        record BoneSpec(String name, int parent, Vector3fc pivot, List<Cube> cubes) {
        }

        record AnchorSpec(EquipmentSlot slot, String bone, Vector3fc point) {
        }

        record AttachmentSpec(String name, String bone, Matrix4fc rest) {
        }

        final int segments;
        float scale = 1;
        final List<Bone> bones = new ArrayList<>();
        private final List<BoneSpec> specs = new ArrayList<>();
        final Map<String, Vector3fc> defaultAngles = new LinkedHashMap<>();
        final Set<EquipmentSlot> worn = EnumSet.noneOf(EquipmentSlot.class);
        final Set<EquipmentSlot> held = EnumSet.noneOf(EquipmentSlot.class);
        final List<AnchorSpec> anchors = new ArrayList<>();
        final List<AttachmentSpec> attachments = new ArrayList<>();

        Builder(int segments) {
            this.segments = segments;
        }

        Builder root(String name, float x, float y, float z) {
            return add(name, -1, x, y, z);
        }

        Builder bone(String name, String parent, float x, float y, float z) {
            for (int i = 0; i < specs.size(); i++) {
                if (specs.get(i).name().equals(parent)) {
                    return add(name, i, x, y, z);
                }
            }
            throw new IllegalArgumentException("No bone " + parent);
        }

        private Builder add(String name, int parent, float x, float y, float z) {
            specs.add(new BoneSpec(name, parent, new Vector3f(x, y, z), new ArrayList<>()));
            bones.clear();
            for (int i = 0; i < specs.size(); i++) {
                BoneSpec spec = specs.get(i);
                bones.add(new Bone(spec.name(), i, spec.parent(), spec.pivot(), Collections.unmodifiableList(spec.cubes())));
            }
            return this;
        }

        Builder cube(String part, Matrix4f rest, float x0, float y0, float z0, float x1, float y1, float z1) {
            return cube(part, rest, x0, y0, z0, x1, y1, z1, 0);
        }

        Builder cube(String part, Matrix4f rest, float x0, float y0, float z0, float x1, float y1, float z1,
                float grow) {
            specs.getLast().cubes().add(new Cube(part, rest, new Vector3f(x0, y0, z0), new Vector3f(x1, y1, z1), grow));
            return this;
        }

        Builder scale(float scale) {
            this.scale = scale;
            return this;
        }

        Builder worn(EquipmentSlot... slots) {
            worn.addAll(List.of(slots));
            return this;
        }

        Builder holds(EquipmentSlot... slots) {
            held.addAll(List.of(slots));
            return this;
        }

        /** Arms held a little out from the sides, as an armor stand's are. */
        Builder armsOut() {
            defaultAngles.put("right_arm", new Vector3f(-15, 0, 10));
            defaultAngles.put("left_arm", new Vector3f(-10, 0, -10));
            return this;
        }

        Builder anchor(EquipmentSlot slot, String bone, float x, float y, float z) {
            anchors.add(new AnchorSpec(slot, bone, new Vector3f(x, y, z)));
            return this;
        }

        Builder attach(String name, String bone, Matrix4f rest) {
            attachments.add(new AttachmentSpec(name, bone, rest));
            return this;
        }
    }
}
