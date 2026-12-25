package com.lincstoel.sablesailing.client.ponder;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlockEntity;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import java.util.HashMap;
import java.util.Map;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Ponder scenes for the Halyard Winch and the Flagpole, all on one small deck (the schematic {@code halyard_winch/ship}):
 * a mast with the winch at its head, a 5 by 4 sail of Windmill Sails hanging below it, a Creative Motor beside the winch,
 * chains under the sail's corners, and a two-block flagpole on top of the mast.
 */
final class SailScenes {
    static final String SCHEMATIC = "halyard_winch/ship";

    private static final BlockPos WINCH = new BlockPos(3, 6, 3);
    private static final BlockPos MOTOR = WINCH.west();
    private static final BlockPos SAIL_FROM = new BlockPos(1, 2, 3);
    private static final BlockPos SAIL_TO = new BlockPos(5, 5, 3);
    private static final BlockPos POLE_TOP = new BlockPos(3, 8, 4);
    /** The wind starts off blowing east, across the camera, so the banner is seen side-on. */
    private static final float EAST = 270;

    /** Honey glue comes with Create Aeronautics, and with it the Symmetric Sail. */
    private static final ResourceLocation HONEY_GLUE = ResourceLocation.fromNamespaceAndPath("simulated", "honey_glue");
    private static final Vector3f HONEY = new Vector3f(1, 232 / 255f, 142 / 255f);

    // Text shared between scenes, or that depends on which mods are there; the rest is written into each scene.

    static final String SAIL_BLOCKS = "sail_blocks";
    static final String SAIL_BLOCKS_AERONAUTICS = "sail_blocks_aeronautics";
    static final String HONEY_GLUE_TEXT = "honey_glue";
    static final String SUPER_GLUE_TEXT = "super_glue";

    static final Map<String, String> SHARED_TEXT = Map.of(
            SAIL_BLOCKS, "Any sail block, such as the Windmill Sail or wool, will work as a sail for your ship",
            SAIL_BLOCKS_AERONAUTICS,
            "Any sail block, such as the Windmill Sail, Symmetric Sail or wool, will work as a sail for your ship",
            HONEY_GLUE_TEXT, "Glue the sail together with Honey Glue",
            SUPER_GLUE_TEXT, "Glue the sail together with Super Glue");

    static void rigging(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("halyard_winch_rigging", "Rigging a Sail");
        setUp(scene);
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(mast(util), Direction.DOWN);
        scene.idle(10);
        scene.world().showSection(util.select().position(WINCH), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(70)
                .text("The Halyard Winch raises and stows a sail")
                .pointAt(util.vector().blockSurface(WINCH, Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        Selection sail = sail(util);
        scene.world().showSection(sail, Direction.DOWN);
        scene.idle(20);
        Item honeyGlue = BuiltInRegistries.ITEM.getOptional(HONEY_GLUE).orElse(null);
        scene.overlay().showText(150)
                .sharedText(SableSailing.rl(honeyGlue != null ? SAIL_BLOCKS_AERONAUTICS : SAIL_BLOCKS))
                .pointAt(util.vector().blockSurface(new BlockPos(1, 4, 3), Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(70);
        scene.world().setBlocks(sail, Blocks.WHITE_WOOL.defaultBlockState(), true);
        scene.idle(90);

        ItemStack glue = honeyGlue != null ? new ItemStack(honeyGlue) : AllItems.SUPER_GLUE.asStack();
        Vec3 firstCorner = util.vector().blockSurface(SAIL_TO.atY(SAIL_FROM.getY()), Direction.NORTH);
        scene.overlay().showControls(firstCorner, Pointing.DOWN, 20).withItem(glue).rightClick();
        scene.idle(6);
        scene.effects().emitParticles(firstCorner, scene.effects().simpleParticleEmitter(
                new DustParticleOptions(HONEY, 1), Vec3.ZERO), 10, 2);
        scene.idle(24);
        Vec3 secondCorner = util.vector().blockSurface(SAIL_FROM.atY(SAIL_TO.getY()), Direction.NORTH);
        scene.overlay().showControls(secondCorner, Pointing.DOWN, 20).withItem(glue).rightClick();
        scene.idle(6);
        AABB corner = new AABB(SAIL_TO.atY(SAIL_FROM.getY()));
        AABB box = new AABB(Vec3.atLowerCornerOf(SAIL_FROM), Vec3.atLowerCornerOf(SAIL_TO.offset(1, 1, 1)));
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.OUTPUT, corner, corner, 1);
        scene.overlay().chaseBoundingBoxOutline(PonderPalette.OUTPUT, corner, box, 160);
        scene.idle(10);
        scene.overlay().showText(70)
                .sharedText(SableSailing.rl(honeyGlue != null ? HONEY_GLUE_TEXT : SUPER_GLUE_TEXT))
                .colored(PonderPalette.OUTPUT)
                .pointAt(util.vector().blockSurface(new BlockPos(1, 3, 3), Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        Vec3 winchFront = util.vector().blockSurface(WINCH, Direction.NORTH);
        scene.overlay().showControls(winchFront, Pointing.DOWN, 30).rightClick();
        scene.idle(7);
        scene.effects().indicateSuccess(WINCH);
        scene.overlay().showText(80)
                .text("Right-click the Halyard Winch to assemble the sail")
                .pointAt(winchFront)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);
    }

    static void reefing(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("halyard_winch_reefing", "Reefing a Sail");
        setUp(scene);
        Map<BlockPos, BlockState> sailBlocks = sailBlocks(util);
        SetSail set = new SetSail(WINCH, Direction.DOWN, sailBlocks);
        Selection sail = sail(util);
        Selection kinetics = util.select().fromTo(MOTOR, WINCH);
        Vec3 winchFront = util.vector().blockSurface(WINCH, Direction.NORTH);

        // It starts set, as the last scene left it, but with Windmill Sails to show off their bare cloth.
        placeSail(scene, SetSail.frameless(sailBlocks));
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(mast(util).add(sail).add(kinetics), Direction.DOWN);
        scene.idle(20);
        scene.overlay().showText(60)
                .text("Turning the winch reefs the sail")
                .pointAt(winchFront)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(70);

        furl(scene, set, sail, kinetics);
        scene.overlay().showText(70)
                .text("One way furls it into a roll along the winch...")
                .pointAt(util.vector().blockSurface(new BlockPos(1, 5, 3), Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(REEF_TICKS);
        furled(scene, set, kinetics);
        scene.idle(HOLD);

        unfurl(scene, set, sail, kinetics);
        scene.overlay().showText(70)
                .text("...the other way lets it out")
                .pointAt(util.vector().blockSurface(new BlockPos(1, 3, 3), Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(REEF_TICKS);
        unfurled(scene, set, sailBlocks, kinetics);
        scene.idle(HOLD);

        scene.overlay().showControls(winchFront, Pointing.DOWN, 60).rightClick();
        scene.overlay().showFilterSlotInput(winchFront, Direction.NORTH, 60);
        scene.idle(10);
        scene.overlay().showText(70)
                .text("Set how far the shaft must turn to furl the sail all the way")
                .pointAt(winchFront)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showControls(util.vector().topOf(WINCH), Pointing.DOWN, 140).withItem(AllItems.GOGGLES.asStack());
        scene.idle(10);
        scene.overlay().showText(145)
                .text("Engineer's Goggles show how much of the sail is out, and how many blocks of it catch the wind")
                .pointAt(util.vector().topOf(WINCH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(155);
    }

    static void stowing(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("halyard_winch_stowing", "Taking a Sail Down");
        setUp(scene);
        Map<BlockPos, BlockState> sailBlocks = sailBlocks(util);
        SetSail set = new SetSail(WINCH, Direction.DOWN, sailBlocks);
        Selection sail = sail(util);
        Selection kinetics = util.select().fromTo(MOTOR, WINCH);
        Vec3 winchFront = util.vector().blockSurface(WINCH, Direction.NORTH);

        // It starts furled, which is just when it can't be taken down.
        scene.world().setBlocks(sail, Blocks.AIR.defaultBlockState(), false);
        placeSail(scene, set.rollBlocks());
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(mast(util).add(sail).add(kinetics), Direction.DOWN);
        scene.idle(20);
        scene.overlay().showControls(winchFront, Pointing.DOWN, 30).rightClick();
        scene.idle(7);
        scene.overlay().showText(70)
                .text("Turn the winch to let the sail all the way out first")
                .colored(PonderPalette.RED)
                .pointAt(winchFront)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);
        unfurl(scene, set, sail, kinetics);
        scene.idle(REEF_TICKS);
        unfurled(scene, set, sailBlocks, kinetics);
        scene.idle(HOLD);
        scene.overlay().showControls(winchFront, Pointing.DOWN, 30).rightClick();
        scene.idle(7);
        placeSail(scene, sailBlocks);
        scene.overlay().showText(130)
                .text("Once it's all the way out, right-click the winch to turn the sail back into blocks")
                .pointAt(winchFront)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(140);

        scene.world().showSection(util.select().position(1, 1, 3).add(util.select().position(5, 1, 3)), Direction.DOWN);
        scene.idle(15);
        Vec3 chain = util.vector().blockSurface(new BlockPos(1, 2, 3), Direction.NORTH);
        scene.overlay().showText(80)
                .text("Chains, carpets and banners can hang in a sail too")
                .pointAt(chain)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);
        scene.overlay().showText(70)
                .text("They're taken in with it, but catch no wind")
                .pointAt(chain)
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);
    }

    static void flagpole(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("flagpole", "Sailing with the Wind");
        setUp(scene);
        SceneWind.start(scene, EAST, 1);
        placeSail(scene, SetSail.frameless(sailBlocks(util)));
        scene.showBasePlate();
        scene.idle(10);
        scene.world().showSection(mast(util).add(sail(util)).add(util.select().fromTo(MOTOR, WINCH)), Direction.DOWN);
        scene.idle(20);
        scene.overlay().showText(70)
                .text("Using your sails effectively means sailing with the wind")
                .pointAt(util.vector().blockSurface(new BlockPos(1, 4, 3), Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.world().showSection(util.select().fromTo(POLE_TOP.below(), POLE_TOP), Direction.DOWN);
        scene.idle(15);
        scene.overlay().showText(70)
                .text("Flagpoles can be placed on your ship to hold banners")
                .pointAt(util.vector().blockSurface(POLE_TOP.below(), Direction.WEST))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showControls(util.vector().blockSurface(POLE_TOP, Direction.WEST), Pointing.LEFT, 30)
                .withItem(new ItemStack(Items.RED_BANNER)).rightClick();
        scene.idle(7);
        scene.world().modifyBlockEntity(POLE_TOP, FlagpoleBlockEntity.class,
                pole -> pole.setBanner(new ItemStack(Items.RED_BANNER)));
        scene.idle(10);
        scene.overlay().showText(80)
                .text("Banners fly with the wind. A slow wind lets them droop")
                .pointAt(util.vector().centerOf(POLE_TOP).add(1, -0.3, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        SceneWind.change(scene, EAST, 12, 40);
        scene.idle(30);
        scene.overlay().showText(80)
                .text("However, a strong wind makes the banner fly proud")
                .pointAt(util.vector().centerOf(POLE_TOP).add(1.2, 0, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        // Round through north, towards the camera, to end up blowing west.
        SceneWind.change(scene, 100, 12, 60);
        scene.idle(50);
        scene.overlay().showText(110)
                .text("The wind direction can change, and not always in your favor. Be prepared to move with the wind")
                .pointAt(util.vector().centerOf(POLE_TOP).add(-1.9, 0, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(120);
    }

    // Building blocks

    /** 16 RPM, the speed shown, takes the default 360 degrees of turning in 75 ticks. */
    private static final int REEF_TICKS = 75;
    /** How long to leave a sail still once it has moved, with nothing new to read, so it can be looked at. */
    private static final int HOLD = 40;
    private static final float RPM = 16;

    private static void setUp(CreateSceneBuilder scene) {
        scene.configureBasePlate(0, 0, 7);
        // Looks at the middle of the mast rather than the deck, so the winch and the flag stay in view.
        scene.scaleSceneView(0.7f);
        scene.setSceneOffsetY(-2);
    }

    private static Selection mast(SceneBuildingUtil util) {
        return util.select().fromTo(3, 1, 4, 3, 6, 4);
    }

    private static Selection sail(SceneBuildingUtil util) {
        return util.select().fromTo(SAIL_FROM, SAIL_TO);
    }

    /** The sail as the schematic has it, of Windmill Sails. */
    private static Map<BlockPos, BlockState> sailBlocks(SceneBuildingUtil util) {
        BlockState state = AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.NORTH);
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        BlockPos.betweenClosed(SAIL_FROM, SAIL_TO).forEach(pos -> blocks.put(pos.immutable(), state));
        return blocks;
    }

    private static void placeSail(CreateSceneBuilder scene, Map<BlockPos, BlockState> blocks) {
        blocks.forEach((pos, state) -> scene.world().setBlock(pos, state, false));
    }

    /** Starts taking the sail in. The blocks of the set sail give way to one being drawn in. */
    private static void furl(CreateSceneBuilder scene, SetSail set, Selection sail, Selection kinetics) {
        scene.world().setBlocks(sail, Blocks.AIR.defaultBlockState(), false);
        SetSail.show(scene, set, 1);
        SetSail.reef(scene, set, 0, REEF_TICKS);
        scene.world().setKineticSpeed(kinetics, -RPM);
        scene.effects().rotationDirectionIndicator(WINCH);
    }

    /** Once the sail is all the way in, its rolls are left as blocks. */
    private static void furled(CreateSceneBuilder scene, SetSail set, Selection kinetics) {
        placeSail(scene, set.rollBlocks());
        SetSail.hide(scene, set);
        scene.world().setKineticSpeed(kinetics, 0);
    }

    private static void unfurl(CreateSceneBuilder scene, SetSail set, Selection sail, Selection kinetics) {
        scene.world().setBlocks(sail, Blocks.AIR.defaultBlockState(), false);
        SetSail.show(scene, set, 0);
        SetSail.reef(scene, set, 1, REEF_TICKS);
        scene.world().setKineticSpeed(kinetics, RPM);
        scene.effects().rotationDirectionIndicator(WINCH);
    }

    private static void unfurled(CreateSceneBuilder scene, SetSail set, Map<BlockPos, BlockState> sailBlocks,
            Selection kinetics) {
        placeSail(scene, SetSail.frameless(sailBlocks));
        SetSail.hide(scene, set);
        scene.world().setKineticSpeed(kinetics, 0);
    }

    private SailScenes() {
    }
}
