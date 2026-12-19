package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.StatueBlock;
import com.lincstoel.sablesailing.statue.StatueBlockEntity.Part;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueItem;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.lincstoel.sablesailing.statue.SavedPose;
import com.lincstoel.sablesailing.statue.SavedPoses;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.UUID;
import java.util.List;
import java.util.Objects;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.GrindstoneScreen;
import net.minecraft.client.gui.screens.inventory.StonecutterScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.armortrim.ArmorTrim;
import net.minecraft.world.item.armortrim.TrimMaterials;
import net.minecraft.world.item.armortrim.TrimPatterns;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector2f;
import org.joml.Vector3f;
import org.lwjgl.glfw.GLFW;

/**
 * Statues to look at and pose. A row of seven on the ground, facing the camera: plain stone; with copied looks;
 * dressed; leaning out with arms raised; standing on its head; kicking; and two more on the side of a pillar and under
 * a ledge. Behind them, one of every model, each with what it can wear and hold. Then the posing screen is worked
 * with the mouse and keyboard, and its result checked on the server, and statues are copied, cleared and carved.
 */
final class StatueScenes {
    /** The row runs along x, every two blocks, at z 0. */
    private static final int[] ROW = {-6, -4, -2, 0, 2, 4, 6};
    /** The dressed one, which the screen is tried on. */
    private static final int DRESSED = 0;
    private static final int LEANING = 2;

    private static int ground;
    private static final FigurePose[] serverPose = {null};
    private static FigurePose sent;

    static void add(HarnessScript script) {
        Minecraft minecraft = Minecraft.getInstance();
        script.then("set up the view", () -> {
            minecraft.options.hideGui = true;
            minecraft.options.guiScale().set(3);
            minecraft.resizeDisplay();
        });
        script.onServer("build the scenes", StatueScenes::build);
        script.onServer("look along the row", level -> lookFrom(level, new Vec3(0.5, ground + 1.9, 9), new Vec3(0.5, ground + 1, 0.5)));
        // Time for the chunks around to be drawn.
        script.waitTicks(80);
        script.screenshot("01_row");
        script.onServer("look at the dressed figure", level -> lookFrom(level, new Vec3(DRESSED + 2.3, ground + 1.7, 3),
                new Vec3(DRESSED + 0.5, ground + 1.1, 0.5)));
        script.screenshot("02_dressed");
        script.onServer("look at the leaning figure", level -> lookFrom(level, new Vec3(LEANING + 3.2, ground + 1.6, 1.8),
                new Vec3(LEANING + 0.5, ground + 1.1, 0.5)));
        script.screenshot("03_leaning");
        script.onServer("look at the pillar", level -> lookFrom(level, new Vec3(-0.5, ground + 3.5, -5),
                new Vec3(-0.5, ground + 3, -12)));
        script.screenshot("04_wall_and_ceiling");
        script.onServer("look at the glass figure beside an armor stand", level -> lookFrom(level,
                new Vec3(-8.5, ground + 1.2, 4.5), new Vec3(-8.5, ground + 1, -0.5)));
        script.screenshot("05_armor_through_glass");
        script.check("the copied looks are kept", () -> {
            StatueBlockEntity copied = client(ROW[1]);
            return copied != null && copied.look(Part.FIGURE).is(Blocks.GOLD_BLOCK)
                    && copied.look(Part.PLATFORM).is(Blocks.OAK_PLANKS);
        });

        addModels(script);
        addScreen(script);
        addCrafting(script);
        addStonecutter(script);
        addSavedPoses(script);
    }

    // --- Every model, side by side ---

    /** The models in a row along x at z {@link #MODELS_Z}, three blocks apart, facing the camera to the south. */
    private static final int MODELS_Z = 20;

    private static int modelX(StatueModel model) {
        return -12 + model.ordinal() * 3;
    }

    private static void addModels(HarnessScript script) {
        script.onServer("look at the first models", level -> lookFrom(level,
                new Vec3(modelX(StatueModel.VILLAGER) + 0.5, ground + 2.4, MODELS_Z + 8.5),
                new Vec3(modelX(StatueModel.VILLAGER) + 0.5, ground + 1.2, MODELS_Z + 0.5)));
        script.waitTicks(40);
        script.screenshot("06_models_player_to_enderman");
        script.onServer("look at the rest", level -> lookFrom(level,
                new Vec3(modelX(StatueModel.PIGLIN) + 0.5, ground + 2.4, MODELS_Z + 7.5),
                new Vec3(modelX(StatueModel.PIGLIN) + 0.5, ground + 1, MODELS_Z + 0.5)));
        script.waitTicks(10);
        script.screenshot("07_models_pillager_to_wolf");
        script.onServer("look at the animals from the side", level -> lookFrom(level,
                new Vec3(modelX(StatueModel.CAT) + 2, ground + 1.5, MODELS_Z + 3.5),
                new Vec3(modelX(StatueModel.CAT) + 2, ground + 0.4, MODELS_Z + 0.5)));
        script.waitTicks(10);
        script.screenshot("08_cat_and_wolf");
        script.onServer("look up at the enderman", level -> lookFrom(level,
                new Vec3(modelX(StatueModel.ENDERMAN) + 3.5, ground + 2.2, MODELS_Z + 3.5),
                new Vec3(modelX(StatueModel.ENDERMAN) + 0.5, ground + 1.6, MODELS_Z + 0.5)));
        script.waitTicks(10);
        script.screenshot("09_enderman");
        script.check("every model stands as carved", () -> {
            for (StatueModel model : StatueModel.values()) {
                if (!(Minecraft.getInstance().level.getBlockEntity(new BlockPos(modelX(model), ground, MODELS_Z))
                        instanceof StatueBlockEntity statue) || statue.model() != model) {
                    return false;
                }
            }
            return true;
        });
    }

    private static void buildModels(ServerLevel level) {
        for (StatueModel model : StatueModel.values()) {
            placeAt(level, new BlockPos(modelX(model), ground, MODELS_Z), Direction.UP, model, statue -> {
                switch (model) {
                    case PLAYER -> dress(level, statue);
                    case SKELETON -> {
                        statue.setItem(EquipmentSlot.HEAD, new ItemStack(Items.CHAINMAIL_HELMET));
                        statue.setItem(EquipmentSlot.CHEST, new ItemStack(Items.IRON_CHESTPLATE));
                        statue.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.BOW));
                    }
                    case PIGLIN -> {
                        statue.setItem(EquipmentSlot.HEAD, new ItemStack(Items.GOLDEN_HELMET));
                        statue.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.GOLDEN_SWORD));
                        statue.setLook(Part.FIGURE, Blocks.PINK_TERRACOTTA.defaultBlockState());
                    }
                    case PILLAGER -> {
                        statue.setItem(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
                        statue.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
                        statue.setLook(Part.FIGURE, Blocks.POLISHED_DEEPSLATE.defaultBlockState());
                    }
                    case VILLAGER -> {
                        statue.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.EMERALD));
                        statue.setLook(Part.FIGURE, Blocks.SPRUCE_PLANKS.defaultBlockState());
                    }
                    case ENDERMAN -> {
                        statue.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.GRASS_BLOCK));
                        statue.setLook(Part.FIGURE, Blocks.OBSIDIAN.defaultBlockState());
                    }
                    case CREEPER -> statue.setLook(Part.FIGURE, Blocks.MOSS_BLOCK.defaultBlockState());
                    case CAT -> statue.setLook(Part.FIGURE, Blocks.ORANGE_TERRACOTTA.defaultBlockState());
                    case WOLF -> {
                        ItemStack armor = new ItemStack(Items.WOLF_ARMOR);
                        armor.set(DataComponents.DYED_COLOR, new DyedItemColor(0x3AB3DA, true));
                        statue.setItem(EquipmentSlot.BODY, armor);
                        statue.setLook(Part.FIGURE, Blocks.WHITE_CONCRETE.defaultBlockState());
                    }
                }
            });
        }
    }

    // --- Working the posing screen ---

    private static void addScreen(HarnessScript script) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos dressed = new BlockPos(DRESSED, 0, 0);
        script.onServer("stand near the dressed figure", level -> lookFrom(level, new Vec3(DRESSED + 2.3, ground + 1.7, 3),
                new Vec3(DRESSED + 0.5, ground + 1.1, 0.5)));
        script.then("open the posing screen", () -> StatueScreen.open(dressed.above(ground)));
        script.check("the posing screen opened", () -> minecraft.screen instanceof StatueScreen);
        script.then("rest the mouse beside the figure", () -> rest(screen()));
        script.screenshot("10_screen");

        script.then("click the right arm", () -> click(screen(), screen().pointOn("right_arm")));
        script.check("the right arm is selected", () -> "right_arm".equals(screen().selectedPart()));
        script.then("hover over the head", () -> {
            Vector2f head = screen().pointOn("head");
            ClientHarness.moveMouse(head.x, head.y);
        });
        script.screenshot("11_screen_arm_selected");

        Quaternionf[] before = {null};
        script.then("drag the arm's x ring a quarter turn", () -> {
            before[0] = screen().workingPose().rotation("right_arm");
            dragRing(screen(), 0, Math.PI / 4, Math.PI * 3 / 4);
        });
        script.then("the arm turned a quarter turn about its x axis", () -> {
            Quaternionf after = screen().workingPose().rotation("right_arm");
            Quaternionf turn = new Quaternionf(before[0]).conjugate().mul(after);
            float degrees = (float) Math.toDegrees(turn.angle());
            Vector3f axis = new Vector3f(turn.x, turn.y, turn.z).normalize();
            script.check("the arm turned a quarter turn about its x axis",
                    Math.abs(degrees - 90) < 10 && Math.abs(axis.x) > 0.95f,
                    "turned " + degrees + " degrees about " + axis);
        });
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("12_screen_arm_raised");

        FigurePose[] raised = {null};
        script.then("undo and redo the turn", () -> {
            raised[0] = screen().workingPose().copy();
            screen().keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
            boolean undone = screen().workingPose().rotation("right_arm").equals(before[0], 1e-4f);
            screen().keyPressed(GLFW.GLFW_KEY_Y, 0, GLFW.GLFW_MOD_CONTROL);
            boolean redone = screen().workingPose().equals(raised[0]);
            script.check("ctrl+z undoes the turn and ctrl+y redoes it", undone && redone,
                    "undone " + undone + ", redone " + redone);
        });

        // Lean the whole figure from the hips until it tips off the platform.
        script.then("grab the hips", () -> {
            Vector2f hips = screen().pointOn("hips");
            screen().mouseClicked(hips.x, hips.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            pointer.set(hips);
        });
        script.check("the hips are selected", () -> "hips".equals(screen().selectedPart()));
        script.waitUntil("lean the hips until the figure is off the platform", () -> {
            screen().mouseDragged(pointer.x, pointer.y + 6, GLFW.GLFW_MOUSE_BUTTON_LEFT, 0, 6);
            pointer.y += 6;
            return !screen().standsOnPlatform();
        }, 40);
        script.then("let go of the hips", () -> screen().mouseReleased(pointer.x, pointer.y, GLFW.GLFW_MOUSE_BUTTON_LEFT));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("13_screen_off_the_platform");
        script.then("click done", () -> click(screen(), centre(button("Done"))));
        script.check("done keeps the screen open while the pose is off the platform",
                () -> minecraft.screen instanceof StatueScreen);
        script.onServer("read the pose kept", level -> serverPose[0] = serverPose(level, dressed));
        script.check("the server kept its old pose", () -> serverPose[0] != null
                && !serverPose[0].equals(screen().workingPose()));
        script.then("undo the lean", () -> screen().keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL));
        script.check("undoing the lean puts it back on the platform", () -> screen().standsOnPlatform());

        String[] selectedBefore = {null};
        script.then("orbit by dragging empty space", () -> {
            selectedBefore[0] = screen().selectedPart();
            Vector2f from = screen().emptyPoint();
            drag(screen(), GLFW.GLFW_MOUSE_BUTTON_LEFT, from, new Vector2f(from).add(70, -25));
        });
        script.check("orbiting keeps the selection", () -> Objects.equals(selectedBefore[0],
                screen().selectedPart()));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("14_screen_orbited");
        script.then("look again from the start", () -> screen().keyPressed(GLFW.GLFW_KEY_HOME, 0, 0));

        float[] yaw = {0};
        script.then("select the platform", () -> {
            yaw[0] = screen().workingPose().yaw();
            click(screen(), screen().pointOnPlatform());
        });
        script.check("the platform is selected", () -> "base".equals(screen().selectedPart()));
        script.then("turn the figure a quarter turn by the platform's ring",
                () -> dragRing(screen(), 1, Math.PI / 4, Math.PI * 3 / 4));
        script.then("the figure turned a quarter turn", () -> {
            float turned = Math.abs(Mth.wrapDegrees(screen().workingPose().yaw() - yaw[0]));
            script.check("the figure turned a quarter turn", Math.abs(turned - 90) < 10, "turned " + turned);
        });
        script.then("hover over the help", () -> {
            Vector2f help = screen().helpPoint();
            ClientHarness.moveMouse(help.x, help.y);
        });
        script.screenshot("15_screen_help");
        script.then("click the help", () -> click(screen(), screen().helpPoint()));
        script.check("clicking the help picks nothing behind it, keeping the platform selected",
                () -> "base".equals(screen().selectedPart()));

        // Turned a quarter turn at a time by the corner button, to pose it as it will be placed on a wall.
        FigurePose[] beforeTurning = {null};
        script.then("click the turn button", () -> {
            beforeTurning[0] = screen().workingPose().copy();
            click(screen(), screen().turnPoint());
        });
        script.then("the turn button lays the figure on its side", () -> {
            Vector2f head = screen().pointOn("head");
            Vector2f platform = screen().platformMiddle();
            Vector2f front = screen().pointOnPlatform();
            script.check("the turn button lays the figure on its side, its head to the right, leaving the pose be",
                    screen().turns() == 1 && screen().workingPose().equals(beforeTurning[0])
                            && head.x > platform.x + 40 && Math.abs(head.y - platform.y) < 40,
                    "turns " + screen().turns() + ", head " + head + ", platform " + platform);
            // As on a wall, where the platform's front faces up: what hangs down here hangs down there.
            script.check("on its side, the platform's front faces up, as it does on a wall", front.y < platform.y - 10,
                    "front " + front + ", middle " + platform);
        });
        script.then("hover over the turn button", () -> {
            Vector2f turn = screen().turnPoint();
            ClientHarness.moveMouse(turn.x, turn.y);
        });
        script.screenshot("15b_screen_turned");
        String[] picked = new String[2];
        script.then("click away, then on the nearer leg and on the platform", () -> {
            click(screen(), screen().emptyPoint());
            click(screen(), screen().pointOn("right_leg"));
            picked[0] = screen().selectedPart();
            click(screen(), screen().pointOnPlatform());
            picked[1] = screen().selectedPart();
        });
        script.then("they are picked", () -> script.check("parts are still picked where they are drawn, turned",
                "right_leg".equals(picked[0]) && "base".equals(picked[1]), String.join(", ", picked)));
        script.then("click the turn button again", () -> click(screen(), screen().turnPoint()));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("15c_screen_upside_down");
        script.then("turn it the rest of the way round", () -> {
            click(screen(), screen().turnPoint());
            click(screen(), screen().turnPoint());
        });
        script.check("four turns stand it back up", () -> screen().turns() == 0
                && screen().pointOn("head").y < screen().pointOnPlatform().y - 40);

        script.then("click done", () -> {
            sent = screen().workingPose().copy();
            click(screen(), centre(button("Done")));
        });
        script.check("done closes the screen", () -> minecraft.screen == null);
        script.waitTicks(4);
        script.onServer("read the pose kept", level -> serverPose[0] = serverPose(level, dressed));
        script.check("the server kept the pose sent", () -> sent.equals(serverPose[0]));
        script.then("the figure in the world shows it", () -> {
            StatueBlockEntity figure = client(DRESSED);
            FigurePose shown = figure == null ? null : figure.getPose();
            script.check("the figure in the world shows it", sent.equals(shown),
                    "sent " + sent.save() + ", shown " + (shown == null ? null : shown.save()));
        });
        script.screenshot("16_posed_in_the_world");

        script.then("open the screen again", () -> StatueScreen.open(dressed.above(ground)));
        script.then("reset the pose", () -> click(screen(), centre(button("Reset Pose"))));
        script.check("reset stands it straight, facing the same way", () -> screen().workingPose()
                .equals(sent.straightened()));
        script.then("press escape", () -> screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        script.check("escape closes the screen", () -> minecraft.screen == null);
        script.waitTicks(4);
        script.onServer("read the pose kept", level -> serverPose[0] = serverPose(level, dressed));
        script.check("escape keeps the pose from before", () -> sent.equals(serverPose[0]));

        int[] opened = {-1, -1};
        script.then("open the wall's and the ceiling's statues", () -> {
            StatueScreen.open(new BlockPos(1, ground + 2, -12));
            opened[0] = minecraft.screen instanceof StatueScreen wall ? wall.turns() : -1;
            StatueScreen.open(new BlockPos(-3, ground + 4, -12));
            opened[1] = minecraft.screen instanceof StatueScreen ceiling ? ceiling.turns() : -1;
            minecraft.setScreen(null);
        });
        script.then("they open turned as they are placed", () -> script.check(
                "the view opens turned as the statue is placed: on its side on a wall, upside down on a ceiling",
                opened[0] == 1 && opened[1] == 2, "wall " + opened[0] + ", ceiling " + opened[1]));

        // Sunk into its platform as a bust, by the platform's arrow; what goes below isn't drawn once it is placed.
        script.then("open the screen again", () -> StatueScreen.open(dressed.above(ground)));
        script.then("select the platform", () -> click(screen(), screen().pointOnPlatform()));
        script.check("the platform has an arrow", () -> screen().arrowPoint() != null);
        script.then("drag the arrow down", () -> {
            Vector2f arrow = screen().arrowPoint();
            screen().mouseClicked(arrow.x, arrow.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
            for (int i = 1; i <= 20; i++) {
                screen().mouseDragged(arrow.x, arrow.y + i * 4, GLFW.GLFW_MOUSE_BUTTON_LEFT, 0, 4);
            }
            screen().mouseReleased(arrow.x, arrow.y + 80, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        });
        script.check("dragging the arrow down sinks the figure by whole pixels, still on its base", () -> {
            float sink = screen().workingPose().sink();
            return sink >= 12 && sink == Math.round(sink) && screen().standsOnPlatform();
        });
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("18_screen_sunk");
        float[] sunk = {0};
        script.then("raise it with alt+g, and undo that", () -> {
            sunk[0] = screen().workingPose().sink();
            screen().keyPressed(GLFW.GLFW_KEY_G, 0, GLFW.GLFW_MOD_ALT);
            boolean upAgain = screen().workingPose().sink() == 0;
            screen().keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL);
            script.check("alt+g raises the figure, and can be undone", upAgain
                    && screen().workingPose().sink() == sunk[0], "raised " + upAgain);
        });
        script.then("click done", () -> {
            sent = screen().workingPose().copy();
            click(screen(), centre(button("Done")));
        });
        script.waitTicks(4);
        script.onServer("read the sunk pose", level -> serverPose[0] = serverPose(level, dressed));
        script.check("the server kept the sunk pose", () -> sent.equals(serverPose[0]) && sent.sink() > 0);
        java.util.Map<BlockPos, net.minecraft.world.level.block.state.BlockState> dug = new java.util.HashMap<>();
        script.onServer("stand it on glass in a pit, through which anything below the base would show", level -> {
            BlockPos below = dressed.above(ground).below();
            for (BlockPos at : BlockPos.betweenClosed(below.offset(-1, -1, -1), below.offset(3, 0, 4))) {
                dug.put(at.immutable(), level.getBlockState(at));
                level.setBlockAndUpdate(at, at.equals(below) ? net.minecraft.world.level.block.Blocks.GLASS
                        .defaultBlockState() : net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
            lookFrom(level, new Vec3(DRESSED + 1.8, ground - 0.4, 2.6), new Vec3(DRESSED + 0.5, ground - 0.1, 0.5));
        });
        script.waitTicks(10);
        script.screenshot("19_bust_in_the_world");
        script.onServer("stand it back up", level -> {
            dug.forEach(level::setBlockAndUpdate);
            lookFrom(level, new Vec3(DRESSED + 2.3, ground + 1.7, 3), new Vec3(DRESSED + 0.5, ground + 1.1, 0.5));
            StatueBlockEntity statue = (StatueBlockEntity) level.getBlockEntity(dressed.above(ground));
            FigurePose standing = statue.getPose().copy();
            standing.setSink(0);
            statue.setPose(standing);
        });

        // A wolf has no hips: its body is its root, picked like any other part, and its tail can be raised.
        BlockPos wolf = new BlockPos(modelX(StatueModel.WOLF), 0, MODELS_Z);
        script.onServer("stand near the wolf", level -> lookFrom(level,
                new Vec3(modelX(StatueModel.WOLF) + 2, ground + 1.5, MODELS_Z + 3),
                new Vec3(modelX(StatueModel.WOLF) + 0.5, ground + 0.5, MODELS_Z + 0.5)));
        script.then("open the wolf's posing screen", () -> StatueScreen.open(wolf.above(ground)));
        script.check("the wolf's posing screen opened", () -> minecraft.screen instanceof StatueScreen);
        script.then("click the tail", () -> click(screen(), screen().pointOn("tail")));
        script.check("the tail is selected", () -> "tail".equals(screen().selectedPart()));
        script.then("raise the tail", () -> dragRing(screen(), 0, Math.PI / 4, Math.PI * 3 / 4));
        script.then("click the head", () -> click(screen(), screen().pointOn("head")));
        script.check("the head is selected", () -> "head".equals(screen().selectedPart()));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("17_screen_wolf");
        script.then("click done", () -> {
            sent = screen().workingPose().copy();
            click(screen(), centre(button("Done")));
        });
        script.check("done closes the wolf's screen", () -> minecraft.screen == null);
        script.waitTicks(4);
        script.onServer("read the wolf's pose", level -> serverPose[0] = serverPose(level, wolf));
        script.check("the server kept the wolf's raised tail", () -> sent.equals(serverPose[0])
                && !sent.isStraight());
    }

    // --- Saved poses ---

    private static SavedPosesDrawer drawer() {
        return screen().savedPoses();
    }

    private static List<String> shown() {
        List<String> names = drawer().shownNames();
        return names == null ? List.of() : names;
    }

    private static void addSavedPoses(HarnessScript script) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockPos dressed = new BlockPos(DRESSED, 0, 0);
        UUID other = UUID.nameUUIDFromBytes("Ferdinand".getBytes());
        FigurePose[] saved = {null};
        script.onServer("stand near the dressed figure", level -> lookFrom(level, new Vec3(DRESSED + 2.3, ground + 1.7, 3),
                new Vec3(DRESSED + 0.5, ground + 1.1, 0.5)));
        script.then("open the posing screen as if on a server", () -> {
            SavedPosesDrawer.onServerForTests = true;
            StatueScreen.open(dressed.above(ground));
        });
        script.waitUntil("the saved poses arrive", () -> drawer().hasLoaded(), 40);
        script.check("the drawer starts closed", () -> !drawer().isOpen() && drawer().shownNames() == null);
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("28_drawer_closed");
        float[] closedTab = {0};
        script.check("closed, the panel and its tab sit in the middle", () -> {
            closedTab[0] = drawer().tabPoint().x;
            int[] span = screen().panelSpan();
            return Math.abs(span[0] + span[1] + SavedPosesDrawer.TAB_WIDTH - 1 - screen().width) <= 2;
        });
        script.then("click the drawer's tab", () -> click(screen(), drawer().tabPoint()));
        script.waitTicks(2);
        script.check("the drawer opens", () -> drawer().isOpen() && drawer().shownNames() != null);
        script.check("opening it slides the panel aside, keeping the two in the middle", () -> {
            int[] span = screen().panelSpan();
            return drawer().tabPoint().x < closedTab[0]
                    && Math.abs(span[0] + span[1] + SavedPosesDrawer.WIDTH - 1 - screen().width) <= 2;
        });
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("29_drawer_empty");

        script.then("raise the right arm", () -> {
            click(screen(), screen().pointOn("right_arm"));
            dragRing(screen(), 0, Math.PI / 4, Math.PI * 3 / 4);
            saved[0] = screen().workingPose().copy();
        });
        script.then("click Save Pose", () -> click(screen(), drawer().saveButtonPoint()));
        script.check("a box asks for a name", () -> drawer().isPrompting());
        script.then("type a name", () -> {
            for (char c : "Arms Up".toCharArray()) {
                screen().charTyped(c, 0);
            }
            rest(screen());
        });
        script.screenshot("30_naming_a_pose");
        script.then("click Save", () -> click(screen(), drawer().promptSavePoint()));
        script.waitUntil("the saved pose is listed", () -> !drawer().isPrompting() && shown().contains("Arms Up"), 40);
        script.onServer("check the file", level -> script.check("the pose is a file named for its owner",
                Files.isRegularFile(SavedPoses.directory(level.getServer())
                        .resolve(minecraft.getUser().getName() + "-Arms Up.nbt")), ""));

        script.onServer("save more poses, one of them another player's", level -> {
            for (String name : List.of("Bow", "Cheer", "Kick", "Point", "Salute")) {
                FigurePose pose = FigurePose.standing();
                pose.setAngles("left_arm", -40 - name.length() * 15, 0, -20);
                pose.setAngles("right_leg", name.length() * 8 - 30, 0, 0);
                SavedPoses.save(level.getServer(), player(level).getUUID(), player(level).getGameProfile().getName(),
                        name, pose, false);
            }
            FigurePose theirs = FigurePose.standing();
            theirs.setAngles("hips", 0, 0, 25);
            theirs.setAngles("left_arm", -170, 0, 0);
            theirs.setAngles("right_arm", -170, 0, 0);
            SavedPoses.save(level.getServer(), other, "Ferdinand", "Reaching", theirs, false);
            SavedPoses.save(level.getServer(), other, "Ferdinand", "Wolf Pose", FigurePose.standing(StatueModel.WOLF),
                    false);
        });
        script.then("ask for the list again", () -> drawer().request(StatueModel.PLAYER));
        script.waitUntil("the new poses are listed", () -> shown().contains("Salute"), 40);
        script.check("only my own poses show at first", () -> shown().equals(
                List.of("Arms Up", "Bow", "Cheer", "Kick", "Point", "Salute")));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("31_drawer_my_poses");

        script.then("tick Other players", () -> {
            for (GuiEventListener child : screen().children()) {
                if (child instanceof net.minecraft.client.gui.components.Checkbox box) {
                    click(screen(), new Vector2f(box.getX() + 4, box.getY() + 4));
                }
            }
        });
        script.check("the other player's pose shows, but not one for another model", () -> shown().contains("Reaching")
                && !shown().contains("Wolf Pose"));
        script.then("hover over a picture", () -> {
            Vector2f picture = drawer().picturePoint("Cheer");
            ClientHarness.moveMouse(picture.x, picture.y);
        });
        script.screenshot("32_pose_tooltip");

        script.then("reset the pose and use the saved one", () -> {
            click(screen(), centre(button("Reset Pose")));
            click(screen(), drawer().namePoint("Arms Up"));
        });
        script.check("clicking a card puts its pose on the figure, facing as it did", () -> {
            FigurePose expected = saved[0].copy();
            return screen().workingPose().equals(expected);
        });
        script.then("undo using it", () -> screen().keyPressed(GLFW.GLFW_KEY_Z, 0, GLFW.GLFW_MOD_CONTROL));
        script.check("using a saved pose can be undone", () -> screen().workingPose().isStraight()
                || !screen().workingPose().equals(saved[0]));
        script.then("redo it", () -> screen().keyPressed(GLFW.GLFW_KEY_Y, 0, GLFW.GLFW_MOD_CONTROL));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("33_pose_used");

        script.then("search for the other player by name", () -> {
            drawer().focusSearch();
            drawer().search("ferd");
        });
        script.check("searching finds poses by their player's name", () -> shown().equals(List.of("Reaching")));
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("34_search_by_player");
        script.then("press escape in the search box", () -> screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        script.check("escape leaves the search box, not the screen", () -> minecraft.screen instanceof StatueScreen
                && !drawer().searchFocused());
        script.then("clear the search", () -> drawer().search(""));

        script.then("hold the delete key", () -> {
            SavedPosesDrawer.notOperatorForTests = true;
            ClientSavedPoses.deleteHeldForTests = true;
            Vector2f picture = drawer().picturePoint("Bow");
            ClientHarness.moveMouse(picture.x, picture.y);
        });
        script.screenshot("35_delete_held");
        script.then("hover over the other player's picture", () -> {
            Vector2f picture = drawer().picturePoint("Reaching");
            ClientHarness.moveMouse(picture.x, picture.y);
        });
        script.check("another player's pose has no bin, and says why", () -> drawer().tooltipHints("Reaching")
                .contains("You do not have permission to delete this pose"));
        script.screenshot("35b_no_permission");
        script.then("click the bin on Bow", () -> click(screen(), drawer().picturePoint("Bow")));
        script.waitUntil("Bow is deleted", () -> !shown().contains("Bow") && drawer().undoPoint() != null, 40);
        script.onServer("check the files", level -> {
            Path directory = SavedPoses.directory(level.getServer());
            script.check("deleting a pose deletes its file", !Files.exists(directory.resolve(
                    player(level).getGameProfile().getName() + "-Bow.nbt"))
                    && Files.exists(directory.resolve("Ferdinand-Reaching.nbt")), "");
        });
        script.then("let go of the delete key", () -> {
            ClientSavedPoses.deleteHeldForTests = false;
            rest(screen());
        });
        script.screenshot("36_undo_delete");
        script.then("click Undo", () -> click(screen(), drawer().undoPoint()));
        script.waitUntil("Bow is back", () -> shown().contains("Bow"), 40);
        script.onServer("check Bow's file", level -> script.check("undoing a delete puts the file back",
                Files.isRegularFile(SavedPoses.directory(level.getServer())
                        .resolve(player(level).getGameProfile().getName() + "-Bow.nbt")), ""));
        script.check("the offer to undo is gone", () -> drawer().undoPoint() == null);

        script.then("hold the delete key as an operator and click the bin on the other player's pose", () -> {
            SavedPosesDrawer.notOperatorForTests = false;
            ClientSavedPoses.deleteHeldForTests = true;
            click(screen(), drawer().picturePoint("Reaching"));
        });
        script.check("an operator is asked before deleting another player's pose", () -> drawer().isConfirming()
                && !drawer().promptSaveActive());
        script.then("let go of the delete key", () -> ClientSavedPoses.deleteHeldForTests = false);
        script.waitTicks(12);
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("37_delete_theirs");
        script.then("press escape twice quickly", () -> {
            screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
        });
        script.check("the second escape doesn't close the screen", () -> minecraft.screen instanceof StatueScreen
                && !drawer().isPrompting() && shown().contains("Reaching"));

        script.then("save under a name already used", () -> {
            click(screen(), drawer().saveButtonPoint());
            drawer().typeName("cheer");
            rest(screen());
        });
        script.check("a name already used is warned of as it is typed, but can still be saved", () ->
                drawer().promptWarning() != null && drawer().promptWarning().contains("replace")
                        && drawer().promptSaveActive());
        script.screenshot("38_name_taken");
        script.then("click Save", () -> click(screen(), drawer().promptSavePoint()));
        script.waitUntil("the box asks whether to replace it", () -> drawer().isConfirming(), 40);
        script.check("Replace waits a moment, so that a second click can't replace", () -> !drawer().promptSaveActive());
        script.then("click where Save was again at once", () -> click(screen(), drawer().promptSavePoint()));
        script.check("the second click replaced nothing", () -> drawer().isConfirming());
        script.then("press escape", () -> screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        script.check("escape goes back to the name", () -> drawer().isPrompting() && !drawer().isConfirming());
        script.then("click Save again", () -> click(screen(), drawer().promptSavePoint()));
        script.waitUntil("the box asks again", () -> drawer().isConfirming(), 40);
        script.waitTicks(12);
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("39_replace_pose");
        FigurePose[] replacing = {null};
        script.then("click Replace", () -> {
            replacing[0] = screen().workingPose().copy();
            click(screen(), drawer().promptSavePoint());
        });
        script.waitUntil("the pose is replaced", () -> !drawer().isPrompting(), 40);
        script.onServer("check the replaced pose", level -> {
            SavedPose kept = SavedPoses.findOwn(level.getServer(), player(level).getUUID(), "Cheer");
            FigurePose expected = replacing[0].copy();
            expected.setYaw(0);
            Path directory = SavedPoses.directory(level.getServer());
            String owner = player(level).getGameProfile().getName();
            script.check("replacing keeps the new pose under the name as typed, in one file", kept != null
                    && kept.name().equals("cheer") && kept.pose().equals(expected)
                    && Files.exists(directory.resolve(owner + "-cheer.nbt")), "kept " + kept);
        });
        script.waitUntil("the list shows it once", () -> shown().contains("cheer") && !shown().contains("Cheer"), 40);

        script.then("make the window as small as the game allows", () -> {
            minecraft.getWindow().setWindowed(640, 480);
            minecraft.options.guiScale().set(2);
            minecraft.resizeDisplay();
        });
        script.waitTicks(10);
        script.then("rest the mouse", () -> rest(screen()));
        script.screenshot("40_drawer_smallest");
        script.check("the drawer fits the smallest window", () -> {
            Vector2f save = drawer().saveButtonPoint();
            return save.x + 60 <= screen().width && drawer().isOpen();
        });
        script.then("close the screen", () -> {
            screen().keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0);
            SavedPosesDrawer.onServerForTests = false;
        });
    }

    // --- Switching models at a stonecutter ---

    private static final BlockPos STONECUTTER = new BlockPos(8, 0, 4);

    private static void addStonecutter(HarnessScript script) {
        Minecraft minecraft = Minecraft.getInstance();
        script.onServer("open a stonecutter with a posed statue", level -> {
            ServerPlayer player = player(level);
            player.getInventory().clearContent();
            BlockPos stonecutter = STONECUTTER.above(ground);
            level.setBlockAndUpdate(stonecutter, Blocks.STONECUTTER.defaultBlockState());
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new StonecutterMenu(id, inventory,
                    ContainerLevelAccess.create(level, stonecutter)), Component.translatable("container.stonecutter")));
            player.containerMenu.getSlot(StonecutterMenu.INPUT_SLOT).set(posedItem(level));
            player.containerMenu.broadcastChanges();
            for (StatueModel model : StatueModel.values()) {
                player.getInventory().add(StatueItem.blank(1, model));
            }
        });
        script.waitUntil("the stonecutter screen opens", () -> minecraft.screen instanceof StonecutterScreen, 100);
        script.waitTicks(4);
        script.check("the stonecutter offers every model", () ->
                ((StonecutterScreen) minecraft.screen).getMenu().getNumRecipes() == StatueModel.values().length);
        script.then("hover over the creeper", () -> {
            StonecutterScreen screen = (StonecutterScreen) minecraft.screen;
            // Listed by name: the plain statue, then cat, creeper and so on, four to a row, each 16 wide, from (52, 14).
            ClientHarness.moveMouse(screen.getGuiLeft() + 52 + 2 * 16 + 8, screen.getGuiTop() + 14 + 9);
        });
        script.screenshot("26_stonecutter");
        script.onServer("pick the creeper", level -> {
            ServerPlayer player = player(level);
            StonecutterMenu menu = (StonecutterMenu) player.containerMenu;
            List<RecipeHolder<StonecutterRecipe>> recipes = menu.getRecipes();
            for (int i = 0; i < recipes.size(); i++) {
                if (StatueItem.model(recipes.get(i).value().getResultItem(level.registryAccess())) == StatueModel.CREEPER) {
                    menu.clickMenuButton(player, i);
                }
            }
            menu.broadcastChanges();
        });
        script.waitTicks(4);
        script.check("the result is a blank creeper", () -> {
            ItemStack result = ((StonecutterScreen) minecraft.screen).getMenu().getSlot(StonecutterMenu.RESULT_SLOT)
                    .getItem();
            return StatueItem.model(result) == StatueModel.CREEPER && !StatueItem.isPosed(result);
        });
        script.then("hover over the result", () -> hoverSlot(StonecutterMenu.RESULT_SLOT));
        script.screenshot("27_stonecutter_creeper");
        script.then("close the stonecutter", () -> minecraft.screen.onClose());
        script.waitUntil("the stonecutter closes", () -> minecraft.screen == null, 40);
    }

    // --- Copying and clearing poses at a crafting table and a grindstone ---

    private static final BlockPos TABLE = new BlockPos(4, 0, 4);
    private static final BlockPos GRINDSTONE = new BlockPos(6, 0, 4);

    /** A statue item posed as the leaning one in the row is. */
    private static ItemStack posedItem(ServerLevel level) {
        StatueBlockEntity leaning = (StatueBlockEntity) level.getBlockEntity(new BlockPos(ROW[4], ground, 0));
        ItemStack stack = StatueItem.blank(1, StatueModel.PLAYER);
        StatueItem.setPose(stack, leaning.getPose());
        return stack;
    }

    private static void addCrafting(HarnessScript script) {
        Minecraft minecraft = Minecraft.getInstance();
        script.onServer("open a crafting table with a posed and a blank statue", level -> {
            ServerPlayer player = player(level);
            BlockPos table = TABLE.above(ground);
            level.setBlockAndUpdate(table, Blocks.CRAFTING_TABLE.defaultBlockState());
            player.teleportTo(table.getX() + 0.5, table.getY() + 1, table.getZ() + 2.5);
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new CraftingMenu(id, inventory,
                    ContainerLevelAccess.create(level, table)), Component.translatable("container.crafting")));
            player.containerMenu.getSlot(1).set(posedItem(level));
            player.containerMenu.getSlot(2).set(StatueItem.blank(3, StatueModel.PLAYER));
            player.containerMenu.broadcastChanges();
        });
        script.waitUntil("the crafting screen opens", () -> minecraft.screen instanceof CraftingScreen, 100);
        script.waitTicks(4);
        script.check("a posed and a blank statue make a posed one", () -> {
            ItemStack result = ((CraftingScreen) minecraft.screen).getMenu().getSlot(0).getItem();
            return StatueItem.isPosed(result);
        });
        script.then("hover over the result", () -> hoverSlot(0));
        script.screenshot("20_crafting_a_copy");
        script.then("hover over the posed statue", () -> hoverSlot(1));
        script.screenshot("21_posed_statue_tooltip");

        script.onServer("put two posed statues in the grid", level -> {
            AbstractContainerMenu menu = player(level).containerMenu;
            ItemStack other = posedItem(level);
            FigurePose pose = StatueItem.pose(other);
            pose.setAngles("head", 30, 0, 0);
            StatueItem.setPose(other, pose);
            menu.getSlot(2).set(other);
            menu.broadcastChanges();
        });
        script.waitTicks(4);
        script.check("two posed statues make nothing",
                () -> ((CraftingScreen) minecraft.screen).getMenu().getSlot(0).getItem().isEmpty());
        script.then("rest the mouse", () -> ClientHarness.moveMouse(5, 5));
        script.screenshot("22_two_posed_make_nothing");

        script.onServer("leave one posed statue alone in the grid", level -> {
            AbstractContainerMenu menu = player(level).containerMenu;
            menu.getSlot(2).set(ItemStack.EMPTY);
            menu.broadcastChanges();
        });
        script.waitTicks(4);
        script.check("a posed statue alone makes a blank one", () -> {
            ItemStack result = ((CraftingScreen) minecraft.screen).getMenu().getSlot(0).getItem();
            return StatueItem.isStatue(result) && !StatueItem.isPosed(result);
        });
        script.then("hover over the result", () -> hoverSlot(0));
        script.screenshot("23_clearing_in_the_grid");

        script.onServer("open a grindstone with two posed statues", level -> {
            ServerPlayer player = player(level);
            player.closeContainer();
            player.getInventory().clearContent();
            BlockPos grindstone = GRINDSTONE.above(ground);
            level.setBlockAndUpdate(grindstone, Blocks.GRINDSTONE.defaultBlockState());
            player.openMenu(new SimpleMenuProvider((id, inventory, p) -> new GrindstoneMenu(id, inventory,
                    ContainerLevelAccess.create(level, grindstone)), Component.translatable("container.grindstone_title")));
            player.containerMenu.getSlot(0).set(posedItem(level).copyWithCount(2));
            player.containerMenu.broadcastChanges();
        });
        script.waitUntil("the grindstone screen opens", () -> minecraft.screen instanceof GrindstoneScreen, 100);
        script.waitTicks(4);
        script.then("rest the mouse", () -> ClientHarness.moveMouse(5, 5));
        script.screenshot("24_grindstone");
        script.onServer("take the cleared statues", level -> {
            ServerPlayer player = player(level);
            player.containerMenu.clicked(2, 0, ClickType.QUICK_MOVE, player);
            player.containerMenu.broadcastChanges();
        });
        script.waitTicks(4);
        script.check("the grindstone clears both statues", () -> {
            var menu = ((GrindstoneScreen) minecraft.screen).getMenu();
            ItemStack taken = minecraft.player.getInventory().items.stream()
                    .filter(StatueItem::isStatue).findFirst().orElse(ItemStack.EMPTY);
            return menu.getSlot(0).getItem().isEmpty() && taken.getCount() == 2 && !StatueItem.isPosed(taken);
        });
        script.screenshot("25_grindstone_cleared");
        script.then("close the grindstone", () -> minecraft.screen.onClose());
        script.waitUntil("the grindstone closes", () -> minecraft.screen == null, 40);
    }

    /** Puts the mouse over a slot of the open container screen. */
    private static void hoverSlot(int index) {
        AbstractContainerScreen<?> screen = (AbstractContainerScreen<?>) Minecraft.getInstance().screen;
        Slot slot = screen.getMenu().getSlot(index);
        ClientHarness.moveMouse(screen.getGuiLeft() + slot.x + 8, screen.getGuiTop() + slot.y + 8);
    }

    private static ServerPlayer player(ServerLevel level) {
        return level.getServer().getPlayerList().getPlayers().getFirst();
    }

    private static final Vector2f pointer = new Vector2f();

    private static StatueScreen screen() {
        if (!(Minecraft.getInstance().screen instanceof StatueScreen screen)) {
            throw new IllegalStateException("The posing screen isn't open: " + Minecraft.getInstance().screen);
        }
        return screen;
    }

    private static void rest(StatueScreen screen) {
        Vector2f empty = screen.emptyPoint();
        ClientHarness.moveMouse(empty.x, empty.y);
    }

    private static Button button(String label) {
        for (GuiEventListener child : screen().children()) {
            if (child instanceof Button button && button.getMessage().getString().equals(label)) {
                return button;
            }
        }
        throw new IllegalStateException("No button " + label);
    }

    private static Vector2f centre(Button button) {
        return new Vector2f(button.getX() + button.getWidth() / 2f, button.getY() + button.getHeight() / 2f);
    }

    private static void click(StatueScreen screen, Vector2f at) {
        screen.mouseClicked(at.x, at.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        screen.mouseReleased(at.x, at.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
    }

    private static void drag(StatueScreen screen, int button, Vector2f from, Vector2f to) {
        screen.mouseClicked(from.x, from.y, button);
        Vector2f at = new Vector2f(from);
        for (int i = 1; i <= 10; i++) {
            Vector2f next = new Vector2f(from).lerp(to, i / 10f);
            screen.mouseDragged(next.x, next.y, button, next.x - at.x, next.y - at.y);
            at.set(next);
        }
        screen.mouseReleased(at.x, at.y, button);
    }

    /**
     * Drags round one of the selected part's rings from one angle to another, as a player would follow it. The path is
     * worked out before the drag starts: the ring stays in its plane as the part turns, but its angles turn with it.
     */
    private static void dragRing(StatueScreen screen, int axis, double from, double to) {
        List<Vector2f> path = new ArrayList<>();
        for (int i = 0; i <= 12; i++) {
            Vector2f point = screen.ringPoint(axis, (float) (from + (to - from) * i / 12));
            if (point == null) {
                throw new IllegalStateException("No ring " + axis);
            }
            path.add(point);
        }
        Vector2f at = path.getFirst();
        screen.mouseClicked(at.x, at.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
        for (Vector2f next : path.subList(1, path.size())) {
            screen.mouseDragged(next.x, next.y, GLFW.GLFW_MOUSE_BUTTON_LEFT, next.x - at.x, next.y - at.y);
            at = next;
        }
        screen.mouseReleased(at.x, at.y, GLFW.GLFW_MOUSE_BUTTON_LEFT);
    }

    // --- Building ---

    private static void build(ServerLevel level) {
        level.setDayTime(6000);
        ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);

        place(level, ROW[0], Direction.UP, figure -> {
        });
        place(level, ROW[1], Direction.UP, figure -> {
            figure.setLook(Part.FIGURE, Blocks.GOLD_BLOCK.defaultBlockState());
            figure.setLook(Part.PLATFORM, Blocks.OAK_PLANKS.defaultBlockState());
        });
        place(level, ROW[2], Direction.UP, figure -> {
            figure.setLook(Part.FIGURE, Blocks.OAK_LOG.defaultBlockState());
            figure.setLook(Part.PLATFORM, Blocks.GRASS_BLOCK.defaultBlockState());
        });
        place(level, ROW[3], Direction.UP, figure -> dress(level, figure));
        place(level, ROW[4], Direction.UP, figure -> {
            FigurePose pose = FigurePose.standing();
            pose.setAngles("hips", -30, 0, 0);
            pose.setAngles("left_leg", 30, 0, 0);
            pose.setAngles("right_leg", 30, 0, 0);
            pose.setAngles("right_arm", -160, 0, 15);
            pose.setAngles("left_arm", -120, 0, -25);
            pose.setAngles("head", 25, 0, 0);
            figure.setPose(pose);
            figure.setItem(EquipmentSlot.CHEST, new ItemStack(Items.ELYTRA));
            figure.setItem(EquipmentSlot.MAINHAND, new ItemStack(Items.TRIDENT));
            figure.setItem(EquipmentSlot.HEAD, new ItemStack(Items.CARVED_PUMPKIN));
        });
        place(level, ROW[5], Direction.UP, figure -> {
            FigurePose pose = FigurePose.standing();
            pose.setAngles("hips", 180, 0, 0);
            pose.setAngles("right_leg", 0, 0, 20);
            pose.setAngles("left_leg", 0, 0, -20);
            figure.setPose(pose);
            figure.setLook(Part.FIGURE, Blocks.OAK_LEAVES.defaultBlockState());
            figure.setLook(Part.PLATFORM, Blocks.RED_STAINED_GLASS.defaultBlockState());
        });
        place(level, ROW[6], Direction.UP, figure -> {
            FigurePose pose = FigurePose.standing();
            pose.setAngles("left_leg", -90, 0, 0);
            pose.setAngles("right_arm", -90, 0, 0);
            pose.setAngles("left_arm", -90, 0, 0);
            figure.setPose(pose);
            figure.setLook(Part.FIGURE, Blocks.LIGHT_BLUE_STAINED_GLASS.defaultBlockState());
        });

        placeAt(level, new BlockPos(-8, ground, -1), Direction.UP, figure -> {
            figure.setLook(Part.FIGURE, Blocks.GLASS.defaultBlockState());
            dress(level, figure);
        });
        // A vanilla armor stand dressed the same, to compare sizes with.
        ArmorStand stand = new ArmorStand(level, -9.5, ground, -0.5);
        stand.setYRot(180);
        stand.setYBodyRot(180);
        stand.setYHeadRot(180);
        level.addFreshEntity(stand);
        StatueBlockEntity reference = new StatueBlockEntity(BlockPos.ZERO,
                SailingRegistry.STATUE.get().defaultBlockState());
        dress(level, reference);
        for (EquipmentSlot slot : StatueBlockEntity.SLOTS) {
            stand.setItemSlot(slot, reference.getItem(slot).copy());
        }

        // A pillar with one standing out of its east side, and a ledge with one hanging under it.
        for (int y = 0; y < 6; y++) {
            level.setBlockAndUpdate(new BlockPos(0, ground + y, -12), Blocks.STONE_BRICKS.defaultBlockState());
        }
        for (int x = -4; x <= -1; x++) {
            level.setBlockAndUpdate(new BlockPos(x, ground + 5, -12), Blocks.STONE_BRICKS.defaultBlockState());
        }
        placeAt(level, new BlockPos(1, ground + 2, -12), Direction.EAST, figure -> {
            FigurePose pose = FigurePose.standing();
            pose.setAngles("hips", 0, 0, 0);
            figure.setPose(pose);
        });
        placeAt(level, new BlockPos(-3, ground + 4, -12), Direction.DOWN, figure -> {
        });
        buildModels(level);
    }

    private static void dress(ServerLevel level, StatueBlockEntity figure) {
        var registries = level.registryAccess();
        ItemStack chest = new ItemStack(Items.DIAMOND_CHESTPLATE);
        chest.set(DataComponents.TRIM, new ArmorTrim(
                registries.registryOrThrow(Registries.TRIM_MATERIAL).getHolderOrThrow(TrimMaterials.GOLD),
                registries.registryOrThrow(Registries.TRIM_PATTERN).getHolderOrThrow(TrimPatterns.COAST)));
        ItemStack boots = new ItemStack(Items.LEATHER_BOOTS);
        boots.set(DataComponents.DYED_COLOR, new DyedItemColor(0xB02E26, true));
        ItemStack sword = new ItemStack(Items.DIAMOND_SWORD);
        sword.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
        figure.setItem(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        figure.setItem(EquipmentSlot.CHEST, chest);
        figure.setItem(EquipmentSlot.LEGS, new ItemStack(Items.GOLDEN_LEGGINGS));
        figure.setItem(EquipmentSlot.FEET, boots);
        figure.setItem(EquipmentSlot.MAINHAND, sword);
        figure.setItem(EquipmentSlot.OFFHAND, new ItemStack(Items.SHIELD));
    }

    /** One of the row, on the ground, facing the camera to the south. */
    private static void place(ServerLevel level, int x, Direction facing, Consumer<StatueBlockEntity> setup) {
        placeAt(level, new BlockPos(x, ground, 0), facing, setup);
    }

    private static void placeAt(ServerLevel level, BlockPos pos, Direction facing,
            Consumer<StatueBlockEntity> setup) {
        placeAt(level, pos, facing, StatueModel.PLAYER, setup);
    }

    /** A statue carved as {@code model}, with all its blocks, as its item would place it. */
    private static void placeAt(ServerLevel level, BlockPos pos, Direction facing, StatueModel model,
            Consumer<StatueBlockEntity> setup) {
        BlockState base = SailingRegistry.STATUE.get().defaultBlockState().setValue(StatueBlock.FACING, facing);
        int segments = model.segments();
        for (int i = 0; i < segments; i++) {
            level.setBlockAndUpdate(pos.relative(facing, i),
                    base.setValue(StatueBlock.SEGMENT, i).setValue(StatueBlock.TOP, i == segments - 1));
        }
        StatueBlockEntity statue = (StatueBlockEntity) level.getBlockEntity(pos);
        statue.applyComponentsFromItemStack(StatueItem.blank(1, model));
        statue.setChanged();
        setup.accept(statue);
        level.sendBlockUpdated(pos, base, base, Block.UPDATE_CLIENTS);
    }

    /** Puts the player's eye at {@code eye}, flying, looking at {@code target}. */
    private static void lookFrom(ServerLevel level, Vec3 eye, Vec3 target) {
        ServerPlayer player = player(level);
        Vec3 toward = target.subtract(eye);
        float yaw = (float) Math.toDegrees(Math.atan2(-toward.x, toward.z));
        float pitch = (float) -Math.toDegrees(Math.atan2(toward.y, Math.sqrt(toward.x * toward.x + toward.z * toward.z)));
        player.getAbilities().flying = true;
        player.onUpdateAbilities();
        player.teleportTo(level, eye.x, eye.y - player.getEyeHeight(), eye.z, yaw, pitch);
    }

    private static FigurePose serverPose(ServerLevel level, BlockPos pos) {
        return level.getBlockEntity(pos.above(ground)) instanceof StatueBlockEntity figure ? figure.getPose().copy() : null;
    }

    private static StatueBlockEntity client(int x) {
        return Minecraft.getInstance().level.getBlockEntity(new BlockPos(x, ground, 0))
                instanceof StatueBlockEntity figure ? figure : null;
    }

    private StatueScenes() {
    }
}
