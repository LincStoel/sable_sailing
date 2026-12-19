package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueBlockEntity.Part;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.EntityModelSet;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.entity.layers.ElytraLayer;
import net.minecraft.client.renderer.entity.layers.HumanoidArmorLayer;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.FastColor;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Crackiness;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;
import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * Draws a statue: its platform and figure, each cut from a block's faces pixel for pixel like a carving, and what it
 * wears and holds, drawn as vanilla draws it on the mob the figure is carved as.
 */
public final class FigureDrawer {
    private static final RandomSource RANDOM = RandomSource.create();
    /** The platform, in model space without the figure's yaw: 14 pixels wide and 1 thick, under the feet. */
    private static final Vector3fc PLATFORM_MIN = new Vector3f(-FigureRig.PLATFORM_HALF_WIDTH, FigureRig.FEET,
            -FigureRig.PLATFORM_HALF_WIDTH);
    private static final Vector3fc PLATFORM_MAX = new Vector3f(FigureRig.PLATFORM_HALF_WIDTH,
            FigureRig.FEET + FigureRig.PLATFORM_THICKNESS, FigureRig.PLATFORM_HALF_WIDTH);

    /**
     * The faces of a block in model space, where y points down and the figure faces -z. Each has its outward normal,
     * the way its texture runs across and down, and the side of the copied block whose texture it takes.
     */
    private record Face(Vector3fc normal, Vector3fc across, Vector3fc down, Direction side) {
    }

    private static final List<Face> FACES = List.of(
            new Face(new Vector3f(0, -1, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 0, 1), Direction.UP),
            new Face(new Vector3f(0, 1, 0), new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1), Direction.DOWN),
            new Face(new Vector3f(0, 0, -1), new Vector3f(1, 0, 0), new Vector3f(0, 1, 0), Direction.SOUTH),
            new Face(new Vector3f(0, 0, 1), new Vector3f(-1, 0, 0), new Vector3f(0, 1, 0), Direction.NORTH),
            new Face(new Vector3f(1, 0, 0), new Vector3f(0, 0, 1), new Vector3f(0, 1, 0), Direction.EAST),
            new Face(new Vector3f(-1, 0, 0), new Vector3f(0, 0, -1), new Vector3f(0, 1, 0), Direction.WEST));

    /** Vanilla humanoid models posed like the figure, for the equipment layers to follow, by the armor they wear. */
    private final Wearer player;
    private final Wearer skeleton;
    private final Wearer piglin;
    /** Wolf armor, drawn on vanilla's wolf armor model posed like the figure. */
    private final ModelPart wolfArmor;
    private final ItemInHandRenderer inHand;
    /** An armor stand for each statue, never added to the world, that holds its equipment for the layers. */
    private final Map<StatueBlockEntity, ArmorStand> stands = new WeakHashMap<>();

    private static final Map<Crackiness.Level, ResourceLocation> WOLF_ARMOR_CRACKS = Map.of(
            Crackiness.Level.LOW, ResourceLocation.withDefaultNamespace("textures/entity/wolf/wolf_armor_crackiness_low.png"),
            Crackiness.Level.MEDIUM, ResourceLocation.withDefaultNamespace("textures/entity/wolf/wolf_armor_crackiness_medium.png"),
            Crackiness.Level.HIGH, ResourceLocation.withDefaultNamespace("textures/entity/wolf/wolf_armor_crackiness_high.png"));

    public FigureDrawer(EntityModelSet models) {
        inHand = Minecraft.getInstance().getEntityRenderDispatcher().getItemInHandRenderer();
        player = new Wearer(models, ModelLayers.PLAYER, ModelLayers.PLAYER_INNER_ARMOR, ModelLayers.PLAYER_OUTER_ARMOR, inHand);
        skeleton = new Wearer(models, ModelLayers.PLAYER, ModelLayers.SKELETON_INNER_ARMOR,
                ModelLayers.SKELETON_OUTER_ARMOR, inHand);
        piglin = new Wearer(models, ModelLayers.PLAYER, ModelLayers.PIGLIN_INNER_ARMOR, ModelLayers.PIGLIN_OUTER_ARMOR,
                inHand);
        wolfArmor = models.bakeLayer(ModelLayers.WOLF_ARMOR);
    }

    /**
     * Draws the statue posed as {@code rig}, with the pose stack in the platform's space. Cut, as a placed statue is,
     * nothing of the figure or what it wears below the platform's top is drawn.
     */
    public void draw(StatueBlockEntity statue, FigureRig rig, PoseStack pose, MultiBufferSource buffers,
            int light, float partialTick, boolean cut) {
        BaseCut cutting = cut ? new BaseCut(buffers, pose.last().pose()) : null;
        drawFigure(statue.look(Part.FIGURE), statue.look(Part.PLATFORM), statue.getLevel(), statue.getBlockPos(), rig,
                pose, buffers, light, cutting);
        pose.pushPose();
        pose.mulPose(FigureRig.entityToPlatform(rig.yaw()));
        drawEquipment(statue, rig, pose, cutting != null ? cutting : buffers, light, partialTick);
        pose.popPose();
        if (cutting != null) {
            cutting.finish();
        }
    }

    /** Draws a figure and its platform alone, with the pose stack in the platform's space, cut as a placed one is. */
    public void drawFigure(BlockState figureLook, BlockState platformLook, @Nullable BlockAndTintGetter level,
            BlockPos pos, FigureRig rig, PoseStack pose, MultiBufferSource buffers, int light) {
        BaseCut cutting = new BaseCut(buffers, pose.last().pose());
        drawFigure(figureLook, platformLook, level, pos, rig, pose, buffers, light, cutting);
        cutting.finish();
    }

    private void drawFigure(BlockState figureLook, BlockState platformLook, @Nullable BlockAndTintGetter level,
            BlockPos pos, FigureRig rig, PoseStack pose, MultiBufferSource buffers, int light,
            @Nullable BaseCut cutting) {
        pose.pushPose();
        pose.mulPose(FigureRig.entityToPlatform(0));
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        Look platform = Look.of(platformLook, level, pos);
        cube(pose.last(), buffers.getBuffer(platform.type), platform, PLATFORM_MIN, PLATFORM_MAX, light);
        pose.popPose();

        pose.pushPose();
        pose.mulPose(FigureRig.entityToPlatform(rig.yaw()));
        pose.scale(1 / 16f, 1 / 16f, 1 / 16f);
        Look figure = Look.of(figureLook, level, pos);
        VertexConsumer stone = (cutting != null ? cutting : buffers).getBuffer(figure.type);
        for (StatueModel.Bone bone : rig.model().bones()) {
            for (StatueModel.Cube cube : bone.cubes()) {
                pose.pushPose();
                pose.mulPose(rig.cube(bone, cube));
                cube(pose.last(), stone, figure, cube.grownMin(), cube.grownMax(), light);
                pose.popPose();
            }
        }
        pose.popPose();
    }

    /** What the statue wears and holds, with the pose stack in the space vanilla draws an entity's model in. */
    private void drawEquipment(StatueBlockEntity statue, FigureRig rig, PoseStack pose,
            MultiBufferSource buffers, int light, float partialTick) {
        if (statue.getLevel() == null) {
            return;
        }
        ArmorStand stand = stands.computeIfAbsent(statue, f -> new ArmorStand(EntityType.ARMOR_STAND, f.getLevel()));
        boolean wearing = false;
        for (EquipmentSlot slot : StatueBlockEntity.SLOTS) {
            ItemStack stack = statue.getItem(slot);
            if (stand.getItemBySlot(slot) != stack) {
                stand.setItemSlot(slot, stack);
            }
            wearing |= !stack.isEmpty();
        }
        if (!wearing) {
            return;
        }
        stand.setPos(statue.getBlockPos().getCenter());
        float age = statue.getLevel().getGameTime() + partialTick;
        switch (rig.model()) {
            case PLAYER, PILLAGER, ENDERMAN -> player.render(rig, stand, pose, buffers, light, partialTick, age);
            case SKELETON -> skeleton.render(rig, stand, pose, buffers, light, partialTick, age);
            case PIGLIN -> piglin.render(rig, stand, pose, buffers, light, partialTick, age);
            case VILLAGER -> drawCrossedArmsItem(rig, stand, pose, buffers, light);
            // An armor stand has no body slot, so the armor is the statue's own.
            case WOLF -> drawWolfArmor(rig, statue.getItem(EquipmentSlot.BODY), pose, buffers, light);
            case CREEPER, CAT -> {
            }
        }
    }

    /** What a villager holds, in front of its crossed arms as vanilla draws it. */
    private void drawCrossedArmsItem(FigureRig rig, ArmorStand stand, PoseStack pose, MultiBufferSource buffers,
            int light) {
        ItemStack held = stand.getItemBySlot(EquipmentSlot.MAINHAND);
        Matrix4f at = rig.attachment("crossed_arms");
        if (held.isEmpty() || at == null) {
            return;
        }
        pose.pushPose();
        pose.mulPose(inBlocks(at));
        inHand.renderItem(stand, held, ItemDisplayContext.GROUND, false, pose, buffers, light);
        pose.popPose();
    }

    /** Wolf armor as vanilla's layer draws it: the armor, then its dye, then its cracks. */
    private void drawWolfArmor(FigureRig rig, ItemStack stack, PoseStack pose, MultiBufferSource buffers, int light) {
        if (!(stack.getItem() instanceof AnimalArmorItem armor) || armor.getBodyType() != AnimalArmorItem.BodyType.CANINE) {
            return;
        }
        for (String name : List.of("head", "body", "upper_body", "tail", "right_hind_leg", "left_hind_leg",
                "right_front_leg", "left_front_leg")) {
            Matrix4f at = rig.attachment(name);
            if (at != null && wolfArmor.hasChild(name)) {
                set(wolfArmor.getChild(name), at);
            }
        }
        wolfArmor.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(armor.getTexture())), light,
                OverlayTexture.NO_OVERLAY);
        if (stack.is(ItemTags.DYEABLE)) {
            int color = DyedItemColor.getOrDefault(stack, 0);
            if (FastColor.ARGB32.alpha(color) != 0 && armor.getOverlayTexture() != null) {
                wolfArmor.render(pose, buffers.getBuffer(RenderType.entityCutoutNoCull(armor.getOverlayTexture())),
                        light, OverlayTexture.NO_OVERLAY, FastColor.ARGB32.opaque(color));
            }
        }
        Crackiness.Level cracks = Crackiness.WOLF_ARMOR.byDamage(stack);
        if (cracks != Crackiness.Level.NONE) {
            wolfArmor.render(pose, buffers.getBuffer(RenderType.entityTranslucent(WOLF_ARMOR_CRACKS.get(cracks))),
                    light, OverlayTexture.NO_OVERLAY);
        }
    }

    /** A transform in pixels, as the rig gives them, for a pose stack in blocks. */
    private static Matrix4f inBlocks(Matrix4fc pixels) {
        return new Matrix4f().scaling(1 / 16f).mul(pixels).scale(16);
    }

    /**
     * Places a vanilla model part where a transform puts it. Vanilla's parts all hang from the model's origin rather
     * than from each other, so each is given the whole turn of the bones above it.
     */
    private static void set(ModelPart part, Matrix4fc transform) {
        Vector3f at = transform.getTranslation(new Vector3f());
        // Through a matrix: JOML 1.10.5's Quaternionf.getEulerAnglesZYX gets the x angle wrong.
        Vector3f angles = new Matrix3f().set(transform.getNormalizedRotation(new Quaternionf()))
                .getEulerAnglesZYX(new Vector3f());
        part.setPos(at.x, at.y, at.z);
        part.setRotation(angles.x, angles.y, angles.z);
    }

    /** A humanoid model that holds things where the figure's hands are, rather than at the ends of its own arms. */
    private static final class HandsModel extends HumanoidModel<ArmorStand> {
        private final Matrix4f rightHand = new Matrix4f();
        private final Matrix4f leftHand = new Matrix4f();

        HandsModel(ModelPart root) {
            super(root);
            // Models start out young, and an entity's renderer sets this from the entity each frame. Left young, the
            // equipment layers would draw everything at a child's size.
            young = false;
        }

        @Override
        public void translateToHand(HumanoidArm arm, PoseStack pose) {
            pose.mulPose(inBlocks(arm == HumanoidArm.RIGHT ? rightHand : leftHand));
        }
    }

    /**
     * Vanilla's own layers for armor, heads, held items and elytra, so armor trims, enchantment glint and other mods'
     * armor look as they do on a mob, following a humanoid model posed like the figure.
     */
    private static final class Wearer {
        private final HandsModel model;
        private final HumanoidArmorLayer<ArmorStand, HumanoidModel<ArmorStand>, HumanoidModel<ArmorStand>> armor;
        private final CustomHeadLayer<ArmorStand, HumanoidModel<ArmorStand>> head;
        private final ItemInHandLayer<ArmorStand, HumanoidModel<ArmorStand>> hands;
        private final ElytraLayer<ArmorStand, HumanoidModel<ArmorStand>> elytra;

        Wearer(EntityModelSet models, ModelLayerLocation body, ModelLayerLocation inner, ModelLayerLocation outer,
                ItemInHandRenderer inHand) {
            model = new HandsModel(models.bakeLayer(body));
            RenderLayerParent<ArmorStand, HumanoidModel<ArmorStand>> parent = new RenderLayerParent<>() {
                @Override
                public HumanoidModel<ArmorStand> getModel() {
                    return model;
                }

                @Override
                public ResourceLocation getTextureLocation(ArmorStand stand) {
                    return Sheets.ARMOR_TRIMS_SHEET;
                }
            };
            armor = new HumanoidArmorLayer<>(parent, new HumanoidModel<>(models.bakeLayer(inner)),
                    new HumanoidModel<>(models.bakeLayer(outer)), Minecraft.getInstance().getModelManager());
            head = new CustomHeadLayer<>(parent, models, inHand);
            hands = new ItemInHandLayer<>(parent, inHand);
            elytra = new ElytraLayer<>(parent, models);
        }

        void render(FigureRig rig, ArmorStand stand, PoseStack pose, MultiBufferSource buffers, int light,
                float partialTick, float age) {
            setPart(model.head, rig, "head");
            model.hat.copyFrom(model.head);
            setPart(model.body, rig, "body");
            setPart(model.rightArm, rig, "right_arm");
            setPart(model.leftArm, rig, "left_arm");
            setPart(model.rightLeg, rig, "right_leg");
            setPart(model.leftLeg, rig, "left_leg");
            setHand(model.rightHand, rig, "right_hand");
            setHand(model.leftHand, rig, "left_hand");
            armor.render(pose, buffers, light, stand, 0, 0, partialTick, age, 0, 0);
            head.render(pose, buffers, light, stand, 0, 0, partialTick, age, 0, 0);
            hands.render(pose, buffers, light, stand, 0, 0, partialTick, age, 0, 0);
            // The elytra layer places its wings from the model's origin rather than the body, so it is moved with
            // the body.
            pose.pushPose();
            model.body.translateAndRotate(pose);
            elytra.render(pose, buffers, light, stand, 0, 0, partialTick, age, 0, 0);
            pose.popPose();
        }

        private static void setPart(ModelPart part, FigureRig rig, String name) {
            Matrix4f at = rig.attachment(name);
            if (at != null) {
                set(part, at);
            }
        }

        private static void setHand(Matrix4f hand, FigureRig rig, String name) {
            Matrix4f at = rig.attachment(name);
            hand.set(at != null ? at : new Matrix4f());
        }
    }

    /**
     * Draws a box in model space. Each face shows the middle of the matching side of the block it copies, a pixel of
     * texture to a pixel of box, so the figure looks carved from that block.
     */
    private static void cube(PoseStack.Pose pose, VertexConsumer buffer, Look look, Vector3fc min, Vector3fc max,
            int light) {
        Vector3f size = new Vector3f(max).sub(min);
        Vector3f middle = new Vector3f(min).add(max).mul(0.5f);
        Vector3f corner = new Vector3f();
        for (Face face : FACES) {
            float depth = Math.abs(face.normal.dot(size)) / 2;
            float across = Math.abs(face.across.dot(size));
            float down = Math.abs(face.down.dot(size));
            float u0 = (16 - Math.min(across, 16)) / 32;
            float v0 = (16 - Math.min(down, 16)) / 32;
            TextureAtlasSprite sprite = look.sprites[face.side.ordinal()];
            int color = look.colors[face.side.ordinal()];
            for (int i = 0; i < 4; i++) {
                // Counter-clockwise from outside: down the near edge, across the bottom, back up.
                float a = i < 2 ? 0 : 1;
                float b = i == 1 || i == 2 ? 1 : 0;
                corner.set(middle).fma(depth, face.normal).fma((a - 0.5f) * across, face.across)
                        .fma((b - 0.5f) * down, face.down);
                buffer.addVertex(pose, corner.x, corner.y, corner.z).setColor(color)
                        .setUv(sprite.getU(u0 + a * (1 - 2 * u0)), sprite.getV(v0 + b * (1 - 2 * v0)))
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                        .setNormal(pose, face.normal.x(), face.normal.y(), face.normal.z());
            }
        }
    }

    /** The texture and tint of each side of a block, and the render type to draw it with. */
    private record Look(RenderType type, TextureAtlasSprite[] sprites, int[] colors) {
        static Look of(BlockState state, @Nullable BlockAndTintGetter level, BlockPos pos) {
            Minecraft minecraft = Minecraft.getInstance();
            BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
            RANDOM.setSeed(42);
            boolean translucent = model.getRenderTypes(state, RANDOM, ModelData.EMPTY).contains(RenderType.translucent());
            TextureAtlasSprite[] sprites = new TextureAtlasSprite[6];
            int[] colors = new int[6];
            for (Direction side : Direction.values()) {
                BakedQuad quad = quad(model, state, side);
                sprites[side.ordinal()] = quad != null ? quad.getSprite() : model.getParticleIcon(ModelData.EMPTY);
                colors[side.ordinal()] = quad != null && quad.isTinted()
                        ? 0xFF000000 | minecraft.getBlockColors().getColor(state, level, pos, quad.getTintIndex())
                        : 0xFFFFFFFF;
            }
            return new Look(translucent ? Sheets.translucentCullBlockSheet() : Sheets.cutoutBlockSheet(), sprites, colors);
        }

        /** The first quad on a side of the block's model, whether or not it is culled with that side. */
        @Nullable
        private static BakedQuad quad(BakedModel model, BlockState state, Direction side) {
            RANDOM.setSeed(42);
            List<BakedQuad> culled = model.getQuads(state, side, RANDOM, ModelData.EMPTY, null);
            if (!culled.isEmpty()) {
                return culled.getFirst();
            }
            RANDOM.setSeed(42);
            for (BakedQuad quad : model.getQuads(state, null, RANDOM, ModelData.EMPTY, null)) {
                if (quad.getDirection() == side) {
                    return quad;
                }
            }
            return null;
        }
    }
}
