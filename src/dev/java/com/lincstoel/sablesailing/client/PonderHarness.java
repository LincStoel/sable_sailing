package com.lincstoel.sablesailing.client;

import com.google.gson.GsonBuilder;
import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlock;
import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.FigureRig;
import com.lincstoel.sablesailing.statue.StatueBlock;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.HorizontalAxisKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import java.io.IOException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.function.Supplier;
import net.createmod.ponder.foundation.PonderIndex;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.TextWindowElement;
import net.createmod.ponder.foundation.instruction.TextInstruction;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.createmod.ponder.foundation.ui.PonderUI;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Vec3i;
import net.minecraft.locale.Language;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import org.joml.Vector3f;

/**
 * The Ponder scenes' schematics and a look at the scenes themselves.
 *
 * <p>{@code -PharnessSuite=ponder-schematics} builds each schematic from the code below and saves it into
 * {@code src/main/resources}, so they can be changed here rather than by hand in a world. {@code -PharnessSuite=ponder}
 * opens every scene, takes screenshots through each, and writes the English text Ponder wants for them to
 * {@code harness/ponder_lang.json}, to be copied into the lang file.
 */
final class PonderHarness {
    /** Where the schematics are built, well above the flat world's ground. */
    private static final BlockPos ORIGIN = new BlockPos(0, 100, 0);
    /** How long after a keyframe to wait before each screenshot: one as the text comes up, one later on. */
    private static final int[] SHOTS_AFTER = {25, 60};
    /** Where the approved pictures of the scenes are kept, from the project's folder. */
    static final String APPROVED_PICTURES = "src/dev/ponder-pictures";

    // Schematics

    static void addSchematics(HarnessScript script) {
        schematic(script, "halyard_winch/ship", new Vec3i(7, 9, 7), PonderHarness::buildShip);
        schematic(script, "bilge_pump/hull", new Vec3i(9, 6, 9), PonderHarness::buildHull);
        schematic(script, "statue/gallery", new Vec3i(7, 6, 7), PonderHarness::buildGallery);
        schematic(script, "statue/dressing", new Vec3i(7, 3, 7), PonderHarness::buildDressing);
    }

    /** The deck, mast, winch, sail and flagpole that {@code SailScenes} use. */
    private static void buildShip(Placer place) {
        BiConsumer<BlockPos, BlockState> set = place::set;
        BlockPos.betweenClosed(0, 0, 0, 6, 0, 6).forEach(pos -> set.accept(pos.immutable(), Blocks.SPRUCE_PLANKS.defaultBlockState()));
        for (int y = 1; y <= 6; y++) {
            set.accept(new BlockPos(3, y, 4), Blocks.SPRUCE_LOG.defaultBlockState()
                    .setValue(RotatedPillarBlock.AXIS, Direction.Axis.Y));
        }
        set.accept(new BlockPos(3, 6, 3), SailingRegistry.HALYARD_WINCH.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.DOWN)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        set.accept(new BlockPos(2, 6, 3), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        BlockState sail = AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.NORTH);
        BlockPos.betweenClosed(1, 2, 3, 5, 5, 3).forEach(pos -> set.accept(pos.immutable(), sail));
        BlockState chain = Blocks.CHAIN.defaultBlockState().setValue(ChainBlock.AXIS, Direction.Axis.Y);
        set.accept(new BlockPos(1, 1, 3), chain);
        set.accept(new BlockPos(5, 1, 3), chain);
        set.accept(new BlockPos(3, 7, 4), SailingRegistry.FLAGPOLE.get().defaultBlockState().setValue(FlagpoleBlock.TOP, false));
        set.accept(new BlockPos(3, 8, 4), SailingRegistry.FLAGPOLE.get().defaultBlockState().setValue(FlagpoleBlock.TOP, true));
    }

    /** An open boat in a shallow sea with a pipe over its side, for {@code PumpScenes}, which add the pump and its motor. */
    private static void buildHull(Placer place) {
        BlockPos.betweenClosed(0, 0, 0, 8, 0, 8).forEach(pos -> place.set(pos.immutable(), Blocks.SAND.defaultBlockState()));
        BlockPos.betweenClosed(0, 1, 0, 8, 3, 8).forEach(pos -> {
            boolean inHull = pos.getY() >= 2 && pos.getX() >= 1 && pos.getX() <= 7 && pos.getZ() >= 2 && pos.getZ() <= 6;
            if (!inHull) {
                place.set(pos.immutable(), Blocks.WATER.defaultBlockState());
            }
        });
        BlockState plank = Blocks.SPRUCE_PLANKS.defaultBlockState();
        BlockPos.betweenClosed(1, 2, 2, 7, 4, 6).forEach(pos -> {
            boolean side = pos.getX() == 1 || pos.getX() == 7 || pos.getZ() == 2 || pos.getZ() == 6;
            if (pos.getY() == 2 || side) {
                place.set(pos.immutable(), plank);
            }
        });
        place.set(new BlockPos(4, 3, 4), SailingRegistry.BILGE_PUMP.get().defaultBlockState()
                .setValue(HorizontalAxisKineticBlock.HORIZONTAL_AXIS, Direction.Axis.X));
        place.set(new BlockPos(3, 3, 4), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        List<BlockPos> pipe = List.of(new BlockPos(4, 4, 4), new BlockPos(4, 5, 4), new BlockPos(5, 5, 4),
                new BlockPos(6, 5, 4), new BlockPos(7, 5, 4), new BlockPos(8, 5, 4));
        pipe.forEach(pos -> place.set(pos, AllBlocks.FLUID_PIPE.getDefaultState()));
        // Joined up to each other and to the pump, as placing them by hand would.
        pipe.forEach(place::connect);
        // The scenes put the pump and the motor in themselves: Ponder leaves a block entity behind when its block is
        // replaced, and the first boat has none.
        place.set(new BlockPos(4, 3, 4), Blocks.AIR.defaultBlockState());
        place.set(new BlockPos(3, 3, 4), Blocks.AIR.defaultBlockState());
    }

    /** Statues on the floor, on a wall and hanging from a ceiling, for posing. */
    private static void buildGallery(Placer place) {
        BlockPos.betweenClosed(0, 0, 0, 6, 0, 6).forEach(pos -> place.set(pos.immutable(), Blocks.DARK_OAK_PLANKS.defaultBlockState()));
        BlockState brick = Blocks.STONE_BRICKS.defaultBlockState();
        BlockPos.betweenClosed(0, 1, 6, 6, 5, 6).forEach(pos -> place.set(pos.immutable(), brick));
        BlockPos.betweenClosed(0, 5, 3, 2, 5, 5).forEach(pos -> place.set(pos.immutable(), brick));
        statue(place, new BlockPos(3, 1, 2), Direction.UP, StatueModel.PLAYER);
        statue(place, new BlockPos(5, 2, 5), Direction.NORTH, StatueModel.PLAYER);
        statue(place, new BlockPos(1, 4, 4), Direction.DOWN, StatueModel.PLAYER);
    }

    /** A statue to dress up, and a row of the other creatures a stonecutter carves. */
    private static void buildDressing(Placer place) {
        BlockPos.betweenClosed(0, 0, 0, 6, 0, 6).forEach(pos -> place.set(pos.immutable(), Blocks.DARK_OAK_PLANKS.defaultBlockState()));
        statue(place, new BlockPos(3, 1, 2), Direction.UP, StatueModel.PLAYER);
        statue(place, new BlockPos(1, 1, 5), Direction.UP, StatueModel.CREEPER);
        statue(place, new BlockPos(2, 1, 5), Direction.UP, StatueModel.VILLAGER);
        statue(place, new BlockPos(4, 1, 5), Direction.UP, StatueModel.WOLF);
        statue(place, new BlockPos(5, 1, 5), Direction.UP, StatueModel.CAT);
    }

    /** A statue as placing one would leave it, by someone at the scene's camera, looking south. */
    private static void statue(Placer place, BlockPos base, Direction facing, StatueModel model) {
        int segments = model.segments();
        BlockState state = SailingRegistry.STATUE.get().defaultBlockState().setValue(StatueBlock.FACING, facing);
        for (int i = 0; i < segments; i++) {
            place.set(base.relative(facing, i), state.setValue(StatueBlock.SEGMENT, i).setValue(StatueBlock.TOP, i == segments - 1));
        }
        place.entity(base, (entity, registries) -> {
            FigurePose pose = FigurePose.standing(model);
            pose.setYaw(FigureRig.placedYaw(facing, new Vector3f(0, 0, 1)));
            CompoundTag tag = new CompoundTag();
            tag.put("Pose", pose.save());
            entity.loadCustomOnly(tag, registries);
        });
    }

    /** Puts blocks down where a schematic is built, given where they are in it. */
    private interface Placer {
        void set(BlockPos pos, BlockState state);

        /** Has a block take its shape from those that are now around it. */
        void connect(BlockPos pos);

        void entity(BlockPos pos, BiConsumer<BlockEntity, HolderLookup.Provider> change);
    }

    private interface Builder {
        void build(Placer place);
    }

    private static void schematic(HarnessScript script, String name, Vec3i size, Builder builder) {
        script.onServer("build schematic " + name, level -> {
            BlockPos.betweenClosed(ORIGIN, ORIGIN.offset(size).offset(-1, -1, -1))
                    .forEach(pos -> level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS));
            builder.build(new Placer() {
                @Override
                public void set(BlockPos pos, BlockState state) {
                    // Without neighbour updates, so that each block stays as it is put down.
                    level.setBlock(ORIGIN.offset(pos), state, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }

                @Override
                public void connect(BlockPos pos) {
                    BlockPos at = ORIGIN.offset(pos);
                    level.setBlock(at, Block.updateFromNeighbourShapes(level.getBlockState(at), level, at),
                            Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                }

                @Override
                public void entity(BlockPos pos, BiConsumer<BlockEntity, HolderLookup.Provider> change) {
                    BlockEntity entity = level.getBlockEntity(ORIGIN.offset(pos));
                    change.accept(entity, level.registryAccess());
                    entity.setChanged();
                }
            });
            save(level, name, size);
        });
        script.check("saved schematic " + name, () -> Files.exists(schematicFile(name)));
    }

    private static void save(ServerLevel level, String name, Vec3i size) {
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, ORIGIN, size, false, null);
        try {
            Path file = schematicFile(name);
            Files.createDirectories(file.getParent());
            NbtIo.writeCompressed(template.save(new CompoundTag()), file);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private static Path schematicFile(String name) {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("../src/main/resources/assets")
                .resolve(SableSailing.MOD_ID).resolve("ponder").resolve(name + ".nbt").normalize();
    }

    // Scenes

    /**
     * Goes through every scene, a picture at each keyframe, then compares the pictures with the approved ones (see
     * {@link PictureReview}) and checks that every scene's text is in en_us.json as the scenes have it.
     */
    static void addScenes(HarnessScript script) {
        PICTURES.clear();
        // Up in the open sky, so that what shows behind the Ponder screen is plain, the same each run, and cheap to keep.
        script.onServer("go up into the sky", level -> {
            ServerPlayer player = level.players().getFirst();
            player.getAbilities().flying = true;
            player.onUpdateAbilities();
            player.teleportTo(level, 0.5, 300, 0.5, Set.of(), 0, -10);
        });
        script.waitTicks(40);
        scenes(script, SailingRegistry.HALYARD_WINCH.get());
        scenes(script, SailingRegistry.FLAGPOLE.get());
        scenes(script, SailingRegistry.BILGE_PUMP.get());
        scenes(script, SailingRegistry.STATUE.get());
        script.then("write the Ponder lang", PonderHarness::writeLang);
        script.check("every Ponder text is in en_us.json, as the scenes have it", PonderHarness::langMatches);
        script.waitUntil("save every picture", () -> PICTURES.values().stream().allMatch(Files::exists), 20 * 30);
        script.then("review the pictures", () -> review(script));
    }

    /** The pictures taken, by their name in the review, such as {@code statue_posing/2_60}, in the order taken. */
    private static final Map<String, Path> PICTURES = new LinkedHashMap<>();

    private static Path projectDirectory() {
        return Minecraft.getInstance().gameDirectory.toPath().toAbsolutePath().normalize().getParent();
    }

    private static void review(HarnessScript script) {
        Path out = Minecraft.getInstance().gameDirectory.toPath().resolve("ponder-review");
        List<PictureReview.Result> results = PictureReview.review(PICTURES,
                projectDirectory().resolve(APPROVED_PICTURES), out);
        String report = out.resolve("index.html").toAbsolutePath().normalize().toString();
        for (PictureReview.Result result : results) {
            boolean same = result.verdict() == PictureReview.Verdict.SAME;
            String detail = switch (result.verdict()) {
                case SAME -> "";
                case CHANGED -> String.format(Locale.ROOT, "%.2f%% of it changed; see %s", result.changed() * 100,
                        report);
                default -> result.verdict().label + "; see " + report;
            };
            script.check("picture " + result.name() + " is as approved", same, detail);
        }
    }

    /** Whether en_us.json, as the game loaded it, has every Ponder text the scenes register, word for word. */
    private static boolean langMatches() {
        Map<String, String> lang = new TreeMap<>();
        PonderIndex.getLangAccess().provideLang(SableSailing.MOD_ID, lang::put);
        Language loaded = Language.getInstance();
        List<String> wrong = lang.entrySet().stream()
                .filter(entry -> !entry.getValue().equals(loaded.getOrDefault(entry.getKey(), null)))
                .map(Map.Entry::getKey)
                .toList();
        if (!wrong.isEmpty()) {
            SableSailing.LOGGER.error("[harness] Missing or out of date in en_us.json; the scenes' own text is in "
                    + "run-harness/harness/ponder_lang.json: {}", wrong);
        }
        return wrong.isEmpty();
    }

    /** Opens the Ponder screen for a block, and goes through each of its scenes. */
    private static void scenes(HarnessScript script, ItemLike item) {
        Minecraft minecraft = Minecraft.getInstance();
        String name = item.asItem().toString().replace(':', '_');
        script.then("open Ponder for " + name, () -> minecraft.setScreen(PonderUI.of(new ItemStack(item))));
        script.waitTicks(20);
        // How many scenes there are is only known once the screen is open, so the steps for each are added as it goes.
        script.then("go through the scenes of " + name, () -> {
            PonderUI ui = (PonderUI) minecraft.screen;
            List<PonderScene> scenes = scenes(ui);
            script.insertNext(steps -> {
            for (int i = 0; i < scenes.size(); i++) {
                if (i > 0) {
                    steps.then("next scene", () -> scroll(ui));
                    steps.waitTicks(30);
                }
                PonderScene scene = scenes.get(i);
                String id = scene.getId().getPath();
                steps.check("scene " + id + " is showing", () -> ui.getActiveScene() == scene);
                int keyframes = scene.getKeyframeCount();
                steps.check("scene " + id + " has keyframes", () -> scene.getKeyframeCount() > 0);
                steps.then("time the text of " + id, () -> {
                    List<String> fast = hurriedText(scene);
                    steps.check("scene " + id + " shows its text long enough to read", fast.isEmpty(),
                            String.join("; ", fast));
                });
                // A scene shown for more than one block is the same scene each time.
                if (PICTURES.keySet().stream().anyMatch(picture -> picture.startsWith(id + "/"))) {
                    continue;
                }
                for (int k = 0; k < Math.max(keyframes, 1); k++) {
                    int time = keyframes == 0 ? 0 : scene.getKeyframeTime(k);
                    for (int after : SHOTS_AFTER) {
                        int at = time + after;
                        steps.then("seek " + id + " to " + at, () -> ui.seekToTime(at));
                        steps.waitTicks(4);
                        String shot = "ponder_" + id + "_" + k + "_" + after;
                        PICTURES.put(id + "/" + k + "_" + after, minecraft.gameDirectory.toPath()
                                .resolve("screenshots").resolve(shot + ".png"));
                        steps.screenshot(shot);
                    }
                }
            }
            });
        });
        script.then("close Ponder", () -> minecraft.setScreen(null));
    }

    /**
     * The fastest a scene's text may go by, in characters a tick: one is 20 a second, the most Netflix allows in
     * subtitles for adults. Translations run longer in the same time, so English much faster than that is too fast in
     * them.
     */
    private static final double CHARACTERS_PER_TICK = 1;
    /** How long each text bubble takes to fade in, and again to fade out, on top of the time it's given. */
    private static final int TEXT_FADE_TICKS = 5;

    /** Each of a scene's text bubbles that goes by too fast to read, with how long it has and how long it needs. */
    @SuppressWarnings("unchecked")
    private static List<String> hurriedText(PonderScene scene) {
        try {
            Field schedule = PonderScene.class.getDeclaredField("schedule");
            Field element = TextInstruction.class.getDeclaredField("element");
            Field ticks = TickingInstruction.class.getDeclaredField("totalTicks");
            Field text = TextWindowElement.class.getDeclaredField("textGetter");
            for (Field field : List.of(schedule, element, ticks, text)) {
                field.setAccessible(true);
            }
            List<String> hurried = new ArrayList<>();
            for (Object instruction : (List<?>) schedule.get(scene)) {
                if (!(instruction instanceof TextInstruction bubble)) {
                    continue;
                }
                String words = ((Supplier<String>) text.get(element.get(bubble))).get();
                int shown = ticks.getInt(bubble) - 2 * TEXT_FADE_TICKS;
                int needed = (int) Math.ceil(words.length() / CHARACTERS_PER_TICK);
                if (shown < needed) {
                    hurried.add("\"" + words + "\" is shown for " + shown + " ticks but needs " + needed);
                }
            }
            return hurried;
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    @SuppressWarnings("unchecked")
    private static List<PonderScene> scenes(PonderUI ui) {
        try {
            var field = PonderUI.class.getDeclaredField("scenes");
            field.setAccessible(true);
            return new ArrayList<>((List<PonderScene>) field.get(ui));
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static void scroll(PonderUI ui) {
        try {
            Method scroll = PonderUI.class.getDeclaredMethod("scroll", boolean.class);
            scroll.setAccessible(true);
            scroll.invoke(ui, true);
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private static void writeLang() {
        Map<String, String> lang = new TreeMap<>();
        PonderIndex.getLangAccess().provideLang(SableSailing.MOD_ID, lang::put);
        try {
            Path file = Minecraft.getInstance().gameDirectory.toPath().resolve("harness/ponder_lang.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create().toJson(lang),
                    StandardCharsets.UTF_8);
        } catch (IOException error) {
            throw new IllegalStateException(error);
        }
    }

    private PonderHarness() {
    }
}
