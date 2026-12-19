package com.lincstoel.sablesailing.statue;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import java.lang.reflect.Field;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.model.CreeperModel;
import net.minecraft.client.model.EndermanModel;
import net.minecraft.client.model.IllagerModel;
import net.minecraft.client.model.OcelotModel;
import net.minecraft.client.model.PiglinModel;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.SkeletonModel;
import net.minecraft.client.model.VillagerModel;
import net.minecraft.client.model.WolfModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** That each statue model is its vanilla mob's model, box for box, and stands in the blocks it takes up. */
class StatueModelTest {
    private static final float CLOSE = 1e-3f;

    /** Each vanilla model, baked as the game bakes it. */
    private static final Map<StatueModel, ModelPart> VANILLA = new EnumMap<>(StatueModel.class);
    /** The parts of each vanilla model that a statue must have, by path; the rest, such as hats, it leaves out. */
    private static final Map<StatueModel, Set<String>> REQUIRED = new EnumMap<>(StatueModel.class);

    static {
        Set<String> humanoid = Set.of("head", "body", "right_arm", "left_arm", "right_leg", "left_leg");
        VANILLA.put(StatueModel.PLAYER, LayerDefinition.create(PlayerModel.createMesh(CubeDeformation.NONE, false), 64, 64).bakeRoot());
        REQUIRED.put(StatueModel.PLAYER, humanoid);
        VANILLA.put(StatueModel.SKELETON, SkeletonModel.createBodyLayer().bakeRoot());
        REQUIRED.put(StatueModel.SKELETON, humanoid);
        VANILLA.put(StatueModel.PIGLIN, LayerDefinition.create(PiglinModel.createMesh(CubeDeformation.NONE), 64, 64).bakeRoot());
        REQUIRED.put(StatueModel.PIGLIN, Set.of("head", "head/right_ear", "head/left_ear", "body", "right_arm",
                "left_arm", "right_leg", "left_leg"));
        VANILLA.put(StatueModel.PILLAGER, IllagerModel.createBodyLayer().bakeRoot());
        REQUIRED.put(StatueModel.PILLAGER, Set.of("head", "head/nose", "body", "right_arm", "left_arm", "right_leg",
                "left_leg"));
        VANILLA.put(StatueModel.VILLAGER, LayerDefinition.create(VillagerModel.createBodyModel(), 64, 64).bakeRoot());
        REQUIRED.put(StatueModel.VILLAGER, Set.of("head", "head/nose", "body/jacket", "arms", "right_leg", "left_leg"));
        VANILLA.put(StatueModel.ENDERMAN, EndermanModel.createBodyLayer().bakeRoot());
        REQUIRED.put(StatueModel.ENDERMAN, humanoid);
        VANILLA.put(StatueModel.CREEPER, CreeperModel.createBodyLayer(CubeDeformation.NONE).bakeRoot());
        REQUIRED.put(StatueModel.CREEPER, Set.of("head", "body", "right_hind_leg", "left_hind_leg", "right_front_leg",
                "left_front_leg"));
        VANILLA.put(StatueModel.CAT, LayerDefinition.create(OcelotModel.createBodyMesh(CubeDeformation.NONE), 64, 32).bakeRoot());
        REQUIRED.put(StatueModel.CAT, Set.of("head", "body", "tail1", "tail2", "right_hind_leg", "left_hind_leg",
                "right_front_leg", "left_front_leg"));
        VANILLA.put(StatueModel.WOLF, LayerDefinition.create(WolfModel.createMeshDefinition(CubeDeformation.NONE), 64, 32).bakeRoot());
        REQUIRED.put(StatueModel.WOLF, Set.of("head/real_head", "body", "upper_body", "tail/real_tail",
                "right_hind_leg", "left_hind_leg", "right_front_leg", "left_front_leg"));
    }

    /** Cats and wolves sit, which vanilla sets as they are drawn, so only their boxes are compared, not where. */
    private static boolean sits(StatueModel model) {
        return model == StatueModel.CAT || model == StatueModel.WOLF;
    }

    @Test
    void everyBoxIsOneOfTheVanillaModels() {
        for (StatueModel model : StatueModel.values()) {
            ModelPart root = VANILLA.get(model);
            for (StatueModel.Bone bone : model.bones()) {
                for (StatueModel.Cube cube : bone.cubes()) {
                    String where = model + " " + bone.name() + " " + cube.part();
                    ModelPart part = descendant(root, cube.part());
                    assertNotNull(part, where + " is no vanilla part");
                    assertTrue(cubes(part).stream().anyMatch(c -> sameBox(c, cube)),
                            where + " is none of the part's boxes");
                    if (!sits(model)) {
                        Matrix4f expected = new Matrix4f().scaling(model.scale()).mul(transform(root, cube.part()));
                        assertTrue(expected.equals(cube.rest(), CLOSE),
                                where + " is at\n" + cube.rest() + " not\n" + expected);
                    }
                }
            }
        }
    }

    @Test
    void everyPartOfTheMobIsThere() {
        for (StatueModel model : StatueModel.values()) {
            for (String path : REQUIRED.get(model)) {
                boolean there = model.bones().stream().flatMap(bone -> bone.cubes().stream())
                        .anyMatch(cube -> cube.part().equals(path));
                assertTrue(there, model + " has no " + path);
            }
        }
    }

    @Test
    void catsAndWolvesSitByDefault() {
        for (StatueModel model : List.of(StatueModel.CAT, StatueModel.WOLF)) {
            FigureRig rig = FigureRig.solve(FigurePose.standing(model));
            // Their hind legs lie along the platform, folded under them, rather than standing on it.
            for (String leg : List.of("right_hind_leg", "left_hind_leg")) {
                StatueModel.Bone bone = model.bone(leg);
                Vector3f along = rig.cube(bone, bone.cubes().getFirst()).transformDirection(new Vector3f(0, 1, 0));
                assertEquals(0, along.normalize().y, CLOSE, model + "'s " + leg + " stands");
            }
            // And their bodies are tilted up, from the haunches to the shoulders.
            StatueModel.Bone body = model.bone("body");
            Vector3f spine = rig.cube(body, body.cubes().getFirst()).transformDirection(new Vector3f(0, 1, 0));
            assertTrue(Math.abs(spine.normalize().y) > 0.5f, model + " lies down");
            assertTrue(rig.touchesBase());
        }
    }

    @Test
    void eachStandsInTheBlocksItTakesUp() {
        for (StatueModel model : StatueModel.values()) {
            FigureRig rig = FigureRig.solve(FigurePose.standing(model));
            assertTrue(rig.touchesBase(), model + " doesn't stand");
            float top = Float.POSITIVE_INFINITY;
            for (StatueModel.Bone bone : model.bones()) {
                for (StatueModel.Cube cube : bone.cubes()) {
                    for (Vector3f corner : rig.corners(bone, cube)) {
                        top = Math.min(top, corner.y);
                    }
                }
            }
            // In pixels from the bottom of the platform's block: the platform, then the figure.
            float height = FigureRig.PLATFORM_THICKNESS + FigureRig.FEET - top;
            // As a player's head is, a figure may reach a couple of pixels into the block above its last.
            assertTrue(height <= model.segments() * 16 + 2, model + " is " + height + " pixels tall");
            assertTrue(height > (model.segments() - 1) * 16 + 4, model + " is only " + height + " pixels tall");
        }
    }

    @Test
    void anEndermanTakesUpThreeBlocks() {
        assertEquals(3, StatueModel.ENDERMAN.segments());
        assertEquals(1, StatueModel.CAT.segments());
        assertEquals(1, StatueModel.WOLF.segments());
        VoxelShape[] shapes = FigureShapes.of(FigureRig.solve(FigurePose.standing(StatueModel.ENDERMAN)), Direction.UP);
        assertEquals(3, shapes.length);
        for (VoxelShape shape : shapes) {
            assertFalse(shape.isEmpty());
        }
        // Its head is in the third block.
        assertTrue(shapes[2].max(Direction.Axis.Y) > 0.5);
    }

    @Test
    void equipmentGoesWhereEachCanWearOrHoldIt() {
        assertTrue(StatueModel.PLAYER.holds(EquipmentSlot.MAINHAND));
        assertTrue(StatueModel.VILLAGER.holds(EquipmentSlot.MAINHAND));
        assertFalse(StatueModel.VILLAGER.holds(EquipmentSlot.OFFHAND));
        assertTrue(StatueModel.ENDERMAN.holds(EquipmentSlot.OFFHAND));
        assertTrue(StatueModel.PILLAGER.holds(EquipmentSlot.OFFHAND));
        for (StatueModel model : List.of(StatueModel.CREEPER, StatueModel.CAT, StatueModel.WOLF)) {
            assertFalse(model.hasHands(), model + " has hands");
        }
        // Clicking an enderman's hand, at the end of its long arm, finds the hand.
        FigureRig enderman = FigureRig.solve(FigurePose.standing(StatueModel.ENDERMAN));
        Vector3f hand = new Matrix4f(enderman.bone("right_arm")).transformPosition(new Vector3f(-5, 15, 0));
        assertEquals(EquipmentSlot.MAINHAND, enderman.nearestSlot(hand, StatueModel.ENDERMAN::holds));
        // A wolf's armor is on its body.
        FigureRig wolf = FigureRig.solve(FigurePose.standing(StatueModel.WOLF));
        assertEquals(EquipmentSlot.BODY, wolf.nearestSlot(wolf.pivot("body"), slot -> true));
        // Where vanilla's equipment layers draw from.
        for (StatueModel model : List.of(StatueModel.PLAYER, StatueModel.SKELETON, StatueModel.PIGLIN,
                StatueModel.PILLAGER, StatueModel.ENDERMAN)) {
            for (String part : List.of("head", "body", "right_hand", "left_hand")) {
                assertNotNull(model.attachment(part), model + " has no " + part);
            }
        }
        assertNotNull(StatueModel.VILLAGER.attachment("crossed_arms"));
        assertNotNull(StatueModel.WOLF.attachment("upper_body"));
    }

    @Test
    void posesOfEveryModelAreSavedAndSentWhole() {
        for (StatueModel model : StatueModel.values()) {
            FigurePose pose = FigurePose.standing(model);
            pose.setYaw(45);
            StatueModel.Bone last = model.bones().getLast();
            pose.setAngles(last, 10, -20, 30);
            assertFalse(pose.isStraight());
            FigurePose loaded = FigurePose.load(pose.save());
            assertEquals(pose, loaded, model + " saved");
            assertEquals(model, loaded.model());

            ByteBuf buf = Unpooled.buffer();
            FigurePose.STREAM_CODEC.encode(buf, pose);
            assertEquals(pose, FigurePose.STREAM_CODEC.decode(buf), model + " sent");
        }
        // A player's pose is saved as it always was, without a model.
        assertFalse(FigurePose.standing().save().contains("Model"));
    }

    @Test
    void aPoseIsOnlyOfItsOwnModelsBones() {
        FigurePose cat = FigurePose.standing(StatueModel.CAT);
        StatueModel.Bone playerHead = StatueModel.PLAYER.bone("head");
        try {
            cat.setAngles(playerHead, 10, 0, 0);
            fail("A cat took a player's head");
        } catch (IllegalArgumentException expected) {
            // As it should.
        }
        assertTrue(FigurePose.standing(StatueModel.CAT).straightened().isStraight());
        assertFalse(FigurePose.standing(StatueModel.CAT).equals(FigurePose.standing(StatueModel.WOLF)));
    }

    // --- Vanilla's models ---

    private static boolean sameBox(ModelPart.Cube vanilla, StatueModel.Cube cube) {
        return Math.abs(vanilla.minX - cube.min().x()) < CLOSE && Math.abs(vanilla.minY - cube.min().y()) < CLOSE
                && Math.abs(vanilla.minZ - cube.min().z()) < CLOSE && Math.abs(vanilla.maxX - cube.max().x()) < CLOSE
                && Math.abs(vanilla.maxY - cube.max().y()) < CLOSE && Math.abs(vanilla.maxZ - cube.max().z()) < CLOSE;
    }

    private static ModelPart descendant(ModelPart root, String path) {
        ModelPart part = root;
        for (String name : path.split("/")) {
            if (!part.hasChild(name)) {
                return null;
            }
            part = part.getChild(name);
        }
        return part;
    }

    /** Where vanilla draws a part from, in pixels, as {@link ModelPart#translateAndRotate} places it. */
    private static Matrix4f transform(ModelPart root, String path) {
        Matrix4f transform = new Matrix4f();
        ModelPart part = root;
        for (String name : path.split("/")) {
            part = part.getChild(name);
            transform.translate(part.x, part.y, part.z)
                    .rotate(new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot));
        }
        return transform;
    }

    @SuppressWarnings("unchecked")
    private static List<ModelPart.Cube> cubes(ModelPart part) {
        try {
            Field cubes = ModelPart.class.getDeclaredField("cubes");
            cubes.setAccessible(true);
            return (List<ModelPart.Cube>) cubes.get(part);
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }
}
