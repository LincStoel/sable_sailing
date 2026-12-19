package com.lincstoel.sablesailing.hull;

import static com.lincstoel.sablesailing.sail.SailTests.blow;
import static com.lincstoel.sablesailing.sail.SailTests.call;
import static com.lincstoel.sablesailing.sail.SailTests.fill;
import static com.lincstoel.sablesailing.sail.SailTests.launch;
import static com.lincstoel.sablesailing.sail.SailTests.require;
import static com.lincstoel.sablesailing.sail.SailTests.superGlue;
import static com.lincstoel.sablesailing.sail.SailTests.turnSwivel;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.sail.HalyardWinchBlockEntity;
import com.lincstoel.sablesailing.sail.SailTests.Ship;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup.PointForce;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.List;
import java.util.function.BiConsumer;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

/** Plank rafts on the same pool as in {@link HullTests}. Their bows point to positive z. */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class LateralDragTests {
    private static final String ARENA = "arena";
    private static final BlockPos MIDDLE = new BlockPos(20, 9, 20);
    private static final BlockState PLANKS = Blocks.SPRUCE_PLANKS.defaultBlockState();
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    /** In blocks times blocks per second squared. */
    private static final double PUSH = 60;

    private static void buildRaft(GameTestHelper helper, int halfWidth, int halfLength) {
        HullTests.fillPool(helper);
        fill(helper, new BlockPos(1, 11, 1), new BlockPos(38, 22, 38), AIR);
        build(helper, MIDDLE.offset(-halfWidth, 0, -halfLength), MIDDLE.offset(halfWidth, 0, halfLength), PLANKS);
    }

    /** Puts blocks on the ship, held to the layer above them. */
    private static void build(GameTestHelper helper, BlockPos low, BlockPos high, BlockState state) {
        fill(helper, low, high, state);
        superGlue(helper, low, high.above());
    }

    private static void buildKeel(GameTestHelper helper, int thickness, BlockState state) {
        build(helper, MIDDLE.offset(0, -2, -4), MIDDLE.offset(thickness - 1, -1, 4), state);
    }

    /** Pushes a ship one way until it keeps to the same speed, without letting it turn, and tells how hard that was. */
    private static GameTestSequence measure(GameTestSequence sequence, Ship[] ship, Vector3d way, Consumer<Double> check) {
        return sequence.thenExecuteFor(60, () -> {
            RigidBodyHandle body = RigidBodyHandle.of(ship[0].level());
            Vector3d stray = ship[0].velocity();
            stray.sub(new Vector3d(way).mul(stray.dot(way)));
            stray.y = 0;
            body.addLinearAndAngularVelocity(stray.negate(), body.getAngularVelocity(new Vector3d()).negate());
            body.applyLinearImpulse(ship[0].level().logicalPose().transformNormalInverse(new Vector3d(way).mul(PUSH / 20)));
        }).thenExecute(() -> check.accept(PUSH / ship[0].velocity().dot(way)));
    }

    /** Launches whatever has been built, and compares the drag forwards and sideways. */
    private static GameTestSequence compare(GameTestHelper helper, String what, Ship[] ship, BiConsumer<Double, Double> check) {
        return compare(helper, what, helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(80), ship, check);
    }

    private static GameTestSequence compare(GameTestHelper helper, String what, GameTestSequence sequence, Ship[] ship,
            BiConsumer<Double, Double> check) {
        double[] forward = new double[1];
        measure(sequence, ship, new Vector3d(0, 0, 1), drag -> forward[0] = drag).thenIdle(40);
        return measure(sequence, ship, new Vector3d(1, 0, 0), sideways -> {
            SableSailing.LOGGER.info("{}: drag {} forwards and {} sideways, or {} times as much", what, forward[0], sideways,
                    sideways / forward[0]);
            check.accept(forward[0], sideways);
        }).thenIdle(40);
    }

    @GameTest(template = ARENA, batch = "drag_keel", timeoutTicks = 600)
    public static void keelResistsSlipping(GameTestHelper helper) {
        buildRaft(helper, 2, 6);
        buildKeel(helper, 1, PLANKS);
        compare(helper, "Keel", new Ship[1], (forward, sideways) ->
                require(helper, sideways > 2.5 * forward, "Should barely slip sideways")).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drag_thick_keel", timeoutTicks = 600)
    public static void thickKeelResistsSlipping(GameTestHelper helper) {
        buildRaft(helper, 2, 6);
        buildKeel(helper, 2, PLANKS);
        compare(helper, "Thick keel", new Ship[1], (forward, sideways) ->
                require(helper, sideways > 2 * forward, "Should barely slip sideways")).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drag_square", timeoutTicks = 600)
    public static void squareRaftSlipsAsEver(GameTestHelper helper) {
        buildRaft(helper, 4, 4);
        compare(helper, "Square raft", new Ship[1], (forward, sideways) ->
                require(helper, Math.abs(sideways / forward - 1) < 0.02, "Shouldn't mind which way it goes")).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drag_off", timeoutTicks = 600)
    public static void canBeTurnedOff(GameTestHelper helper) {
        SailingConfig.LATERAL_DRAG.set(0.0);
        SailingConfig.LENGTHWISE_DRAG.set(1.0);
        buildRaft(helper, 2, 6);
        buildKeel(helper, 1, PLANKS);
        compare(helper, "Turned off", new Ship[1], (forward, sideways) ->
                require(helper, Math.abs(sideways / forward - 1) < 0.02, "Shouldn't mind which way it goes")).thenSucceed();
    }

    /** Both ways along, and by as much as it says, for a raft and keel that are slender all through. */
    @GameTest(template = ARENA, batch = "drag_lengthwise", timeoutTicks = 900)
    public static void slidesLengthwise(GameTestHelper helper) {
        buildRaft(helper, 1, 6);
        buildKeel(helper, 1, PLANKS);
        SailingConfig.LENGTHWISE_DRAG.set(1.0);
        Ship[] ship = new Ship[1];
        double[] drag = new double[2];
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(80);
        measure(sequence, ship, new Vector3d(0, 0, 1), full -> {
            drag[0] = full;
            SailingConfig.LENGTHWISE_DRAG.set(SailingConfig.LENGTHWISE_DRAG.getDefault());
        }).thenIdle(40);
        measure(sequence, ship, new Vector3d(0, 0, 1), ahead -> drag[1] = ahead).thenIdle(40);
        measure(sequence, ship, new Vector3d(0, 0, -1), astern -> {
            SableSailing.LOGGER.info("Lengthwise: drag {} to Sable, {} ahead and {} astern", drag[0], drag[1], astern);
            require(helper, drag[1] < 0.5 * drag[0] && drag[1] > 0.2 * drag[0], "Should slide easily, but not without any drag");
            require(helper, Math.abs(astern / drag[1] - 1) < 0.1, "Should slide as easily astern");
        }).thenSucceed();
    }

    /** Taking off as much of Sable's drag as can be should never push a ship along. */
    private static void requireStops(GameTestHelper helper, double leastLean) {
        requireStops(helper, leastLean, () -> {
        }, () -> {
        });
    }

    /**
     * @param beforePush what to do once the ship has settled
     * @param atEnd what else to check once it should have slowed down
     */
    private static void requireStops(GameTestHelper helper, double leastLean, Runnable beforePush, Runnable atEnd) {
        SailingConfig.LENGTHWISE_DRAG.set(0.01);
        SailingConfig.FULL_DRAG_SPEED.set(1000.0);
        Ship[] ship = new Ship[1];
        double[] speed = new double[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE)).thenIdle(100)
                .thenExecute(beforePush)
                .thenExecute(() -> RigidBodyHandle.of(ship[0].level())
                        .addLinearAndAngularVelocity(new Vector3d(0, 0, 1), new Vector3d()))
                .thenExecuteAfter(5, () -> speed[0] = ship[0].velocity().z)
                .thenExecuteAfter(120, () -> {
                    SableSailing.LOGGER.info("Slowed from {} to {}, leaning {}", speed[0], ship[0].velocity(), ship[0].lean());
                    atEnd.run();
                    require(helper, ship[0].lean() >= leastLean, "Should lean by more than " + ship[0].lean());
                    require(helper, Math.abs(ship[0].velocity().z) < 0.8 * speed[0], "Should slow down by itself");
                }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drag_least", timeoutTicks = 600)
    public static void leastDragStillStops(GameTestHelper helper) {
        buildRaft(helper, 1, 6);
        buildKeel(helper, 1, PLANKS);
        requireStops(helper, 0);
    }

    /** A hollow hull with its cargo all on one side. */
    @GameTest(template = ARENA, batch = "drag_least_leaning", timeoutTicks = 600)
    public static void leastDragStopsLeaningHull(GameTestHelper helper) {
        buildRaft(helper, 2, 6);
        build(helper, MIDDLE.offset(-2, 1, -6), MIDDLE.offset(2, 3, 6), PLANKS);
        fill(helper, MIDDLE.offset(-1, 1, -5), MIDDLE.offset(1, 3, 5), AIR);
        fill(helper, MIDDLE.offset(-1, 1, -3), MIDDLE.offset(-1, 1, 3), Blocks.IRON_BLOCK.defaultBlockState());
        requireStops(helper, 8);
    }

    /**
     * Seagrass holds water, but Sable doesn't drag on it, so there is nothing to take off. The keel's lowest layer runs through
     * a meadow of it.
     */
    @GameTest(template = ARENA, batch = "drag_least_seagrass", timeoutTicks = 600)
    public static void leastDragStopsInSeagrass(GameTestHelper helper) {
        buildRaft(helper, 1, 6);
        buildKeel(helper, 1, PLANKS);
        BlockState seagrass = Blocks.SEAGRASS.defaultBlockState();
        BlockPos low = new BlockPos(1, 7, 1);
        BlockPos high = new BlockPos(38, 7, 38);
        // Once the water has settled, and without updates, as seagrass breaks with only water under it and takes the
        // rest of the meadow with it.
        requireStops(helper, 0, () -> BlockPos.betweenClosed(low, high).forEach(pos -> helper.getLevel()
                .setBlock(helper.absolutePos(pos), seagrass, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE)), () -> {
            int kept = 0;
            for (BlockPos pos : BlockPos.betweenClosed(low, high)) {
                kept += helper.getBlockState(pos).is(Blocks.SEAGRASS) ? 1 : 0;
            }
            require(helper, kept == 38 * 38, "Seagrass should all still be there, but only " + kept + " is");
        });
    }

    /** A keel that is knocked off stops working, without the ship being launched again. */
    @GameTest(template = ARENA, batch = "drag_lost_keel", timeoutTicks = 900)
    public static void noticesLostKeel(GameTestHelper helper) {
        buildRaft(helper, 4, 4);
        buildKeel(helper, 1, PLANKS);
        Ship[] ship = new Ship[1];
        GameTestSequence sequence = compare(helper, "Before losing its keel", ship, (forward, sideways) -> {
            require(helper, sideways > 2 * forward, "Should barely slip sideways");
            BlockPos.betweenClosed(MIDDLE.offset(0, -2, -4), MIDDLE.offset(0, -1, 4)).forEach(pos ->
                    helper.getLevel().setBlock(ship[0].at(helper, pos), AIR, Block.UPDATE_ALL));
        });
        compare(helper, "After losing its keel", sequence, ship, (forward, sideways) ->
                require(helper, Math.abs(sideways / forward - 1) < 0.02, "Shouldn't mind which way it goes")).thenSucceed();
    }

    /** With far too much drag for how little it weighs, a ship should still do no worse than stand still. */
    @GameTest(template = ARENA, batch = "drag_strong", timeoutTicks = 300)
    public static void strongDragStaysCalm(GameTestHelper helper) {
        SailingConfig.LATERAL_DRAG.set(100.0);
        HullTests.fillPool(helper);
        fill(helper, new BlockPos(1, 11, 1), new BlockPos(38, 22, 38), AIR);
        build(helper, MIDDLE.offset(0, -1, -4), MIDDLE.offset(0, 0, 4), PLANKS);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE)).thenIdle(40)
                .thenExecute(() -> RigidBodyHandle.of(ship[0].level())
                        .addLinearAndAngularVelocity(new Vector3d(5, 0, 0), new Vector3d(0, 3, 0)))
                .thenExecuteFor(60, () -> require(helper, ship[0].velocity().length() < 5.1
                        && RigidBodyHandle.of(ship[0].level()).getAngularVelocity(new Vector3d()).length() < 5,
                        "It is shaking itself to pieces at " + ship[0].velocity()))
                .thenExecute(() -> require(helper, Math.hypot(ship[0].velocity().x, ship[0].velocity().z) < 0.5,
                        "Should have stopped, but moves at " + ship[0].velocity()))
                .thenSucceed();
    }

    /** What Simulated's contraption diagram goes by. */
    @GameTest(template = ARENA, batch = "drag_shown", timeoutTicks = 300)
    public static void diagramShowsOneForce(GameTestHelper helper) {
        buildRaft(helper, 2, 6);
        buildKeel(helper, 1, PLANKS);
        Ship[] ship = new Ship[1];
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenExecuteAfter(80, () -> ship[0].level().enableIndividualQueuedForcesTracking(true))
                .thenExecuteAfter(2, () -> require(helper, shown(ship[0]).isEmpty(), "A ship at rest has nothing to show"));
        measure(sequence, ship, new Vector3d(1, 0, 0), drag -> {
            List<PointForce> forces = shown(ship[0]);
            require(helper, forces.size() == 1, "Should show one force, not " + forces);
            Vector3d force = ship[0].level().logicalPose().transformNormal(new Vector3d(forces.getFirst().force()));
            double below = ship[0].level().getMassTracker().getCenterOfMass().y() - forces.getFirst().point().y();
            SableSailing.LOGGER.info("Shows {} at {} below the centre of mass", force.mul(40), below);
            require(helper, force.x < -PUSH / 4 && Math.abs(force.z) < 1, "Should point against the slip: " + force);
            require(helper, below > 0.2 && below < 2, "Should be down on the keel, but is " + below + " below the middle");
        }).thenSucceed();
    }

    private static List<PointForce> shown(Ship ship) {
        return ship.level().getOrCreateQueuedForceGroup(SailingRegistry.LATERAL_DRAG_FORCE.get()).getRecordedPointForces();
    }

    private static Block swivelBearing() {
        return BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:swivel_bearing"));
    }

    private static ServerSubLevel heaviest(GameTestHelper helper) {
        ServerSubLevel heaviest = null;
        for (SubLevel level : SubLevelContainer.getContainer(helper.getLevel()).getAllSubLevels()) {
            ServerSubLevel ship = (ServerSubLevel) level;
            if (heaviest == null || ship.getMassTracker().getMass() > heaviest.getMassTracker().getMass()) {
                heaviest = ship;
            }
        }
        return heaviest;
    }

    /** Where the bearing is now. Sable may turn the hull into a new ship when the bearing takes blocks off it. */
    private static BlockEntity findBearing(GameTestHelper helper, ServerSubLevel hull) {
        var box = hull.getPlot().getBoundingBox();
        for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
            if (helper.getLevel().getBlockState(pos).is(swivelBearing())) {
                return helper.getLevel().getBlockEntity(pos);
            }
        }
        throw new IllegalStateException("The bearing is gone");
    }

    private static void turnSlowly(GameTestSequence sequence, BlockEntity[] bearing, double degrees) {
        for (int i = 1; i <= 10; i++) {
            double angle = degrees * i / 10;
            sequence.thenExecuteAfter(1, () -> turnSwivel(bearing[0], angle));
        }
    }

    /** A plank rudder on a swivel bearing under the stern, with nothing but the water to turn the ship. */
    @GameTest(template = ARENA, batch = "drag_rudder", timeoutTicks = 400)
    public static void rudderSteers(GameTestHelper helper) {
        buildRaft(helper, 2, 6);
        buildKeel(helper, 1, PLANKS);
        BlockPos bearingPos = MIDDLE.offset(0, 0, -6);
        helper.setBlock(bearingPos, swivelBearing().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.DOWN));
        BlockPos low = bearingPos.offset(0, -2, -2);
        fill(helper, low, bearingPos.below(), PLANKS);
        superGlue(helper, low, bearingPos.below());
        ServerSubLevel[] hull = new ServerSubLevel[1];
        BlockEntity[] bearing = new BlockEntity[1];
        double[] turned = new double[1];
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, () -> {
            Ship ship = launch(helper, MIDDLE);
            call(helper.getLevel().getBlockEntity(ship.at(helper, bearingPos)), "assemble");
        }).thenExecuteAfter(3, () -> {
            hull[0] = heaviest(helper);
            bearing[0] = findBearing(helper, hull[0]);
        }).thenIdle(40);
        turnSlowly(sequence, bearing, 35);
        sequence.thenExecuteFor(200, () -> {
            RigidBodyHandle body = RigidBodyHandle.of(hull[0]);
            body.applyLinearImpulse(new Vector3d(0, 0, PUSH / 20));
            turned[0] += Math.toDegrees(body.getAngularVelocity(new Vector3d()).y) / 20;
        }).thenExecute(() -> {
            SableSailing.LOGGER.info("The rudder turned the ship {} degrees", turned[0]);
            require(helper, Math.abs(turned[0]) > 5, "Should have turned, but only by " + turned[0] + " degrees");
        }).thenSucceed();
    }

    /** A sail set by a winch on a swivel bearing, at 45 degrees to a wind from the side. */
    private static void reach(GameTestHelper helper, Consumer<Vector3d> check) {
        // Wide enough to stand up to its sail.
        buildRaft(helper, 4, 8);
        build(helper, MIDDLE.offset(0, -2, -6), MIDDLE.offset(0, -1, 6), PLANKS);
        BlockPos bearingPos = MIDDLE.above();
        superGlue(helper, MIDDLE, bearingPos);
        BlockPos winchPos = bearingPos.above();
        helper.setBlock(bearingPos, swivelBearing().defaultBlockState().setValue(BlockStateProperties.FACING, Direction.UP));
        helper.setBlock(winchPos, SailingRegistry.HALYARD_WINCH.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.UP)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        fill(helper, winchPos.offset(-2, 1, 0), winchPos.offset(2, 4, 0),
                AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.NORTH));
        // Towards positive x.
        blow(helper, 270);
        ServerSubLevel[] hull = new ServerSubLevel[1];
        BlockEntity[] bearing = new BlockEntity[1];
        HalyardWinchBlockEntity[] winch = new HalyardWinchBlockEntity[1];
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, () -> {
            Ship ship = launch(helper, MIDDLE);
            BlockEntity swivel = helper.getLevel().getBlockEntity(ship.at(helper, bearingPos));
            call(swivel, "assemble");
            winch[0] = (HalyardWinchBlockEntity) helper.getLevel().getBlockEntity(((BlockPos) call(swivel, "getPlatePos")).above());
        }).thenExecuteAfter(3, () -> {
            hull[0] = heaviest(helper);
            bearing[0] = findBearing(helper, hull[0]);
        }).thenIdle(40);
        turnSlowly(sequence, bearing, 45);
        sequence.thenIdle(10).thenExecute(() -> winch[0].assemble()).thenIdle(110).thenExecute(() -> {
            require(helper, winch[0].isSet(), "The sail isn't set");
            Vector3d velocity = RigidBodyHandle.of(hull[0]).getLinearVelocity(new Vector3d());
            Vector3d cloth = ((ServerSubLevel) Sable.HELPER.getContaining(winch[0])).logicalPose()
                    .transformNormal(new Vector3d(0, 0, 1));
            Vector3d bow = hull[0].logicalPose().transformNormal(new Vector3d(0, 0, 1));
            SableSailing.LOGGER.info("Wind from the side: moves at {}, bow {}, sail faces {}, leaning {}", velocity, bow, cloth,
                    new Ship(hull[0], BlockPos.ZERO).lean());
            // Along the ship and across it.
            check.accept(new Vector3d(velocity.x * bow.z - velocity.z * bow.x, 0, velocity.dot(bow)));
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drag_reach", timeoutTicks = 500)
    public static void sailsAcrossTheWind(GameTestHelper helper) {
        reach(helper, velocity -> require(helper, Math.abs(velocity.z) > 2 * Math.abs(velocity.x),
                "Should go where its bow points, but moves at " + velocity));
    }

    @AfterBatch(batch = "drag_off")
    public static void restoreAfterOff(ServerLevel level) {
        SailingConfig.LATERAL_DRAG.set(SailingConfig.LATERAL_DRAG.getDefault());
        SailingConfig.LENGTHWISE_DRAG.set(SailingConfig.LENGTHWISE_DRAG.getDefault());
    }

    @AfterBatch(batch = "drag_least")
    public static void restoreAfterLeast(ServerLevel level) {
        SailingConfig.LENGTHWISE_DRAG.set(SailingConfig.LENGTHWISE_DRAG.getDefault());
        SailingConfig.FULL_DRAG_SPEED.set(SailingConfig.FULL_DRAG_SPEED.getDefault());
    }

    @AfterBatch(batch = "drag_least_leaning")
    public static void restoreAfterLeaning(ServerLevel level) {
        restoreAfterLeast(level);
    }

    @AfterBatch(batch = "drag_least_seagrass")
    public static void restoreAfterSeagrass(ServerLevel level) {
        restoreAfterLeast(level);
    }

    @AfterBatch(batch = "drag_strong")
    public static void restoreAfterStrong(ServerLevel level) {
        SailingConfig.LATERAL_DRAG.set(SailingConfig.LATERAL_DRAG.getDefault());
    }

    private LateralDragTests() {
    }
}
