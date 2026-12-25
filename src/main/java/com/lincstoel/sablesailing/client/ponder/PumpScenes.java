package com.lincstoel.sablesailing.client.ponder;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.kinetics.base.HorizontalAxisKineticBlock;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.foundation.ponder.CreateSceneBuilder;
import net.createmod.catnip.math.Pointing;
import net.createmod.ponder.api.PonderPalette;
import net.createmod.ponder.api.element.ElementLink;
import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.api.scene.SceneBuildingUtil;
import net.createmod.ponder.api.scene.Selection;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Ponder scenes for the Bilge Pump, on a small open boat afloat in a shallow sea (the schematic {@code bilge_pump/hull}).
 * Ponder has no ships or physics, so the boat's riding high or low is acted out by moving it, and water getting in or
 * being pumped out by filling or emptying its hold a row at a time.
 */
final class PumpScenes {
    static final String SCHEMATIC = "bilge_pump/hull";

    private static final BlockPos PUMP = new BlockPos(4, 3, 4);
    private static final BlockPos MOTOR = PUMP.west();
    /** A plank of the hull's side below the waterline, facing the camera. Ponder's sea can't run in, so it stays air. */
    private static final BlockPos HOLE = new BlockPos(4, 3, 2);
    private static final BlockPos PIPE_END = new BlockPos(8, 5, 4);
    /** How far a flooded hull rides lower than a dry one. */
    private static final double FLOODED = 0.7;

    static void hull(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("bilge_pump_hull", "Keeping a Hull Dry");
        setUp(scene);
        scene.showBasePlate();
        scene.world().showSection(sea(util), Direction.UP);
        scene.idle(10);

        // First a boat without a pump, which fills up and settles low in the water.
        scene.world().setBlocks(hold(util, 3), Blocks.WATER.defaultBlockState(), false);
        ElementLink<WorldSectionElement> unpumped = scene.world().showIndependentSection(
                hull(util).add(util.select().position(PUMP)).add(util.select().position(MOTOR)), Direction.DOWN);
        scene.idle(10);
        scene.world().moveSection(unpumped, new Vec3(0, -FLOODED, 0), 30);
        scene.idle(30);
        scene.overlay().showText(145)
                .text("Without a pump, your ship will fill with water and its compartments won't add to its buoyancy")
                .pointAt(util.vector().centerOf(5, 3, 3).add(0, -FLOODED, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(155);
        scene.world().hideIndependentSection(unpumped, Direction.UP);
        scene.idle(20);

        // Then one with a pump, which keeps the water out.
        scene.world().setBlocks(hold(util, 3), Blocks.AIR.defaultBlockState(), false);
        scene.world().setBlock(PUMP, pump(), false);
        scene.world().setBlock(MOTOR, motor(), false);
        ElementLink<WorldSectionElement> hull = scene.world().showIndependentSection(hull(util), Direction.DOWN);
        scene.world().showSectionAndMerge(util.select().position(PUMP).add(util.select().position(MOTOR)),
                Direction.DOWN, hull);
        scene.idle(20);
        scene.overlay().showText(80)
                .text("With a pump aboard, the whole ship is checked for air it can hold")
                .pointAt(util.vector().topOf(PUMP))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(90);

        scene.overlay().showOutline(PonderPalette.BLUE, "air", hold(util, 3).add(hold(util, 4)), 80);
        scene.idle(10);
        scene.overlay().showText(70)
                .text("An open hull holds air up to its rim")
                .pointAt(util.vector().centerOf(6, 4, 3))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(80);

        scene.overlay().showControls(util.vector().topOf(PUMP), Pointing.DOWN, 120).withItem(AllItems.GOGGLES.asStack());
        scene.idle(10);
        scene.overlay().showText(120)
                .text("Look at the pump with Engineer's Goggles to see how much air the hull holds")
                .pointAt(util.vector().topOf(PUMP))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(130);
    }

    static void flooding(SceneBuilder builder, SceneBuildingUtil util) {
        CreateSceneBuilder scene = new CreateSceneBuilder(builder);
        scene.title("bilge_pump_flooding", "Flooding and Pumping");
        setUp(scene);
        Selection kinetics = util.select().position(PUMP).add(util.select().position(MOTOR));
        scene.world().setBlock(PUMP, pump(), false);
        scene.world().setBlock(MOTOR, motor(), false);
        scene.showBasePlate();
        scene.world().showSection(sea(util), Direction.UP);
        scene.idle(10);
        ElementLink<WorldSectionElement> hull = scene.world().showIndependentSection(hull(util).add(kinetics.copy()),
                Direction.DOWN);
        scene.idle(25);

        scene.world().destroyBlock(HOLE);
        scene.overlay().showOutline(PonderPalette.RED, "hole", util.select().position(HOLE), 80);
        scene.idle(10);
        scene.overlay().showText(80)
                .text("Water gets in through any opening, a little at a time")
                .pointAt(util.vector().blockSurface(HOLE, Direction.NORTH))
                .placeNearTarget()
                .attachKeyFrame();
        // It spreads back from the hole, and the boat settles as it does.
        scene.world().moveSection(hull, new Vec3(0, -FLOODED / 2, 0), 60);
        for (int z = 3; z <= 5; z++) {
            scene.world().setBlocks(row(util, z), Blocks.WATER.defaultBlockState(), false);
            scene.idle(20);
        }
        // Left to settle, with nothing new to read.
        scene.idle(50);

        scene.overlay().showControls(util.vector().topOf(PUMP), Pointing.DOWN, 130).withItem(AllItems.GOGGLES.asStack());
        scene.idle(10);
        scene.overlay().showText(130)
                .text("Engineer's Goggles on the pump show how much of the hull is flooded, and how fast")
                .pointAt(util.vector().topOf(PUMP).add(0, -FLOODED / 2, 0))
                .placeNearTarget()
                .attachKeyFrame();
        scene.idle(140);

        scene.overlay().showControls(util.vector().blockSurface(HOLE, Direction.NORTH), Pointing.DOWN, 20)
                .withItem(new ItemStack(Items.SPRUCE_PLANKS)).rightClick();
        scene.idle(7);
        scene.world().setBlock(HOLE, Blocks.SPRUCE_PLANKS.defaultBlockState(), false);
        scene.idle(15);
        // Slowly at first, then faster: a row of the hold drains in 40 ticks, then one in 15.
        scene.world().setKineticSpeed(kinetics, 16);
        scene.effects().rotationSpeedIndicator(MOTOR);
        scene.overlay().showText(70)
                .text("A turning pump draws the water out of the top")
                .pointAt(util.vector().topOf(PUMP))
                .placeNearTarget()
                .attachKeyFrame();
        Vec3 outlet = util.vector().topOf(PUMP).add(0, -FLOODED / 4, 0);
        scene.world().moveSection(hull, new Vec3(0, FLOODED / 8, 0), 40);
        scene.effects().emitParticles(outlet, scene.effects().simpleParticleEmitter(ParticleTypes.SPLASH,
                new Vec3(0, 0.2, 0)), 2, 40);
        scene.idle(40);
        scene.world().setBlocks(row(util, 5), Blocks.AIR.defaultBlockState(), false);
        scene.idle(40);

        scene.world().setKineticSpeed(kinetics, 64);
        scene.effects().rotationSpeedIndicator(MOTOR);
        scene.overlay().showText(70)
                .text("The faster it turns, the faster the hull drains")
                .pointAt(util.vector().topOf(PUMP))
                .placeNearTarget()
                .attachKeyFrame();
        scene.world().moveSection(hull, new Vec3(0, FLOODED / 8, 0), 15);
        scene.effects().emitParticles(outlet, scene.effects().simpleParticleEmitter(ParticleTypes.SPLASH,
                new Vec3(0, 0.3, 0)), 5, 15);
        scene.idle(15);
        scene.world().setBlocks(row(util, 4), Blocks.AIR.defaultBlockState(), false);
        scene.idle(65);

        scene.world().showSectionAndMerge(pipe(util), Direction.DOWN, hull);
        scene.idle(15);
        scene.overlay().showText(80)
                .text("Pipes on top carry the water away, as if from a Mechanical Pump")
                .pointAt(util.vector().centerOf(6, 5, 4))
                .placeNearTarget()
                .attachKeyFrame();
        scene.world().moveSection(hull, new Vec3(0, FLOODED / 4, 0), 40);
        scene.effects().emitParticles(util.vector().blockSurface(PIPE_END, Direction.EAST),
                scene.effects().simpleParticleEmitter(ParticleTypes.FALLING_WATER, Vec3.ZERO), 3, 50);
        scene.idle(30);
        scene.world().setBlocks(row(util, 3), Blocks.AIR.defaultBlockState(), false);
        scene.idle(60);

        scene.world().setKineticSpeed(kinetics, 0);
        scene.idle(10);
        scene.overlay().showText(100)
                .text("A ship can be too large to hold air. The goggles will say so")
                .colored(PonderPalette.RED)
                .independent(40)
                .attachKeyFrame();
        scene.idle(110);
    }

    // Building blocks

    private static void setUp(CreateSceneBuilder scene) {
        scene.configureBasePlate(0, 0, 9);
        scene.scaleSceneView(0.8f);
        scene.setSceneOffsetY(-1);
    }

    /** All the water around the boat. */
    private static Selection sea(SceneBuildingUtil util) {
        return util.select().fromTo(0, 1, 0, 8, 3, 8).substract(util.select().fromTo(1, 2, 2, 7, 3, 6));
    }

    /** The planks of the boat, with its hold, but without the pump, what drives it, or the pipe. */
    private static Selection hull(SceneBuildingUtil util) {
        return util.select().fromTo(1, 2, 2, 7, 4, 6)
                .substract(util.select().position(PUMP))
                .substract(util.select().position(MOTOR))
                .substract(util.select().position(PUMP.above()));
    }

    /** A layer of the hold. */
    private static Selection hold(SceneBuildingUtil util, int y) {
        return util.select().fromTo(2, y, 3, 6, y, 5);
    }

    /** One row of the bottom of the hold, around the pump and the motor, which water fills last to first. */
    private static Selection row(SceneBuildingUtil util, int z) {
        return util.select().fromTo(2, 3, z, 6, 3, z)
                .substract(util.select().position(PUMP))
                .substract(util.select().position(MOTOR));
    }

    private static Selection pipe(SceneBuildingUtil util) {
        return util.select().fromTo(4, 4, 4, 4, 5, 4).add(util.select().fromTo(5, 5, 4, 8, 5, 4));
    }

    static BlockState pump() {
        return SailingRegistry.BILGE_PUMP.get().defaultBlockState()
                .setValue(HorizontalAxisKineticBlock.HORIZONTAL_AXIS, Direction.Axis.X);
    }

    static BlockState motor() {
        return AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.EAST);
    }

    private PumpScenes() {
    }
}
