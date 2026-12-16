package com.lincstoel.sablesailing.hull;

import static com.lincstoel.sablesailing.sail.SailTests.clearShips;
import static com.lincstoel.sablesailing.sail.SailTests.drive;
import static com.lincstoel.sablesailing.sail.SailTests.fill;
import static com.lincstoel.sablesailing.sail.SailTests.launch;
import static com.lincstoel.sablesailing.sail.SailTests.require;
import static com.lincstoel.sablesailing.sail.SailTests.superGlue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.sail.SailTests.Ship;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.AfterBatch;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Quaterniond;
import org.joml.Vector3d;

/** Stone hulls, which sink like stones unless the air inside holds them up, dropped onto a pool 8 blocks deep. */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class HullTests {
    private static final String ARENA = "arena";
    private static final BlockPos LOW = new BlockPos(14, 10, 16);
    private static final BlockPos HIGH = new BlockPos(24, 14, 24);
    private static final BlockPos PUMP = LOW.offset(2, 1, 2);
    private static final BlockPos MOTOR = PUMP.west();
    private static final BlockPos KEEL = LOW.offset(5, 0, 4);
    /** A block of air in the middle of the hull, just above its floor. */
    private static final BlockPos HOLD = LOW.offset(5, 1, 4);
    private static final int AIR = 9 * 7 * 4;
    private static final BlockState STONE = Blocks.STONE_BRICKS.defaultBlockState();

    private static void fillPool(GameTestHelper helper) {
        clearShips(helper);
        fill(helper, new BlockPos(0, 0, 0), new BlockPos(39, 10, 39), Blocks.GLASS.defaultBlockState());
        fill(helper, new BlockPos(1, 1, 1), new BlockPos(38, 8, 38), Blocks.WATER.defaultBlockState());
        fill(helper, new BlockPos(1, 9, 1), new BlockPos(38, 10, 38), Blocks.AIR.defaultBlockState());
    }

    private static void buildHull(GameTestHelper helper, boolean pump) {
        fillPool(helper);
        fill(helper, LOW, HIGH, STONE);
        fill(helper, LOW.offset(1, 1, 1), HIGH.offset(-1, 0, -1), Blocks.AIR.defaultBlockState());
        if (pump) {
            helper.setBlock(PUMP, SailingRegistry.BILGE_PUMP.get().defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_AXIS, Axis.X));
        }
        superGlue(helper, LOW, HIGH);
    }

    private static void buildDeck(GameTestHelper helper) {
        fill(helper, new BlockPos(LOW.getX(), HIGH.getY(), LOW.getZ()), HIGH, STONE);
    }

    private static Ship launchHull(GameTestHelper helper) {
        return launch(helper, LOW);
    }

    private static BilgePumpBlockEntity pump(GameTestHelper helper, Ship ship) {
        return pump(helper, ship, BlockPos.ZERO);
    }

    /** The pump of a ship that was built some way off from where they usually are. */
    private static BilgePumpBlockEntity pump(GameTestHelper helper, Ship ship, BlockPos shift) {
        return (BilgePumpBlockEntity) helper.getLevel().getBlockEntity(ship.at(helper, PUMP.offset(shift)));
    }

    private static int air(GameTestHelper helper, Ship ship, BlockPos shift) {
        return pump(helper, ship, shift).getUpdateTag(helper.getLevel().registryAccess()).getInt("Air");
    }

    private static CompoundTag shown(GameTestHelper helper, Ship ship) {
        return pump(helper, ship).getUpdateTag(helper.getLevel().registryAccess());
    }

    private static int air(GameTestHelper helper, Ship ship) {
        return shown(helper, ship).getInt("Air");
    }

    private static int water(GameTestHelper helper, Ship ship) {
        return shown(helper, ship).getInt("Water");
    }

    private static void set(GameTestHelper helper, Ship ship, BlockPos pos, BlockState state) {
        helper.getLevel().setBlock(ship.at(helper, pos), state, Block.UPDATE_ALL);
    }

    /** How high a block of the ship is above the floor of the arena. */
    private static double height(GameTestHelper helper, Ship ship, BlockPos pos) {
        return inWorld(helper, ship, pos).y - helper.absolutePos(BlockPos.ZERO).getY();
    }

    private static Vec3 inWorld(GameTestHelper helper, Ship ship, BlockPos pos) {
        return ship.level().logicalPose().transformPosition(ship.at(helper, pos).getCenter());
    }

    private static boolean isDry(GameTestHelper helper, Ship ship, BlockPos pos) {
        return WaterOcclusionContainer.getContainer(helper.getLevel()).isOccluded(inWorld(helper, ship, pos));
    }

    private static void capsize(GameTestHelper helper, Ship ship) {
        RigidBodyHandle.of(ship.level()).teleport(new Vector3d(ship.level().logicalPose().position()),
                new Quaterniond().rotateX(Math.PI));
    }

    private static void log(String what, GameTestHelper helper, Ship ship) {
        SableSailing.LOGGER.info("{}: keel {} up, leaning {}, air {}, water {}, mass {}", what,
                height(helper, ship, KEEL), ship.lean(), air(helper, ship), water(helper, ship),
                ship.level().getMassTracker().getMass());
    }

    @GameTest(template = ARENA, batch = "hull_sinks", timeoutTicks = 300)
    public static void sinksWithoutPump(GameTestHelper helper) {
        buildHull(helper, false);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(200, () -> {
            double height = height(helper, ship[0], KEEL);
            require(helper, height < 3, "Should lie on the bottom, but its keel is " + height + " up");
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_floats", timeoutTicks = 300)
    public static void floatsOnItsAir(GameTestHelper helper) {
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(200, () -> {
            log("Afloat", helper, ship[0]);
            double height = height(helper, ship[0], KEEL);
            require(helper, air(helper, ship[0]) == AIR, "Wrong amount of air: " + air(helper, ship[0]));
            require(helper, water(helper, ship[0]) == 0, "It shouldn't have taken on water");
            require(helper, height > 4 && height < 8, "Should float low in the water, but its keel is " + height + " up");
            require(helper, ship[0].lean() < 5, "It is listing");
            require(helper, ship[0].velocity().length() < 0.2, "It is still bobbing at " + ship[0].velocity());
            require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry");
            require(helper, !isDry(helper, ship[0], KEEL.below()), "The sea under the ship is gone");
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_holed", timeoutTicks = 1200)
    public static void holeFloodsAndSinks(GameTestHelper helper) {
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            BlockPos.betweenClosed(KEEL, KEEL.offset(2, 0, 1)).forEach(pos ->
                    set(helper, ship[0], pos, Blocks.AIR.defaultBlockState()));
        }).thenExecuteAfter(140, () -> {
            log("Holed", helper, ship[0]);
            int water = water(helper, ship[0]);
            require(helper, water > 20 && water < AIR / 2, "Should be flooding slowly, but has taken on " + water);
            require(helper, !isDry(helper, ship[0], HOLD), "The bottom of the hold should be under water");
            require(helper, isDry(helper, ship[0], HOLD.above(3)), "The top of the hold should still be dry");
        }).thenWaitUntil(() -> {
            double height = height(helper, ship[0], KEEL);
            helper.assertTrue(height < 3, "Should sink to the bottom, but its keel is " + height + " up");
        }).thenExecuteAfter(40, () -> {
            log("Sunk", helper, ship[0]);
            require(helper, !isDry(helper, ship[0], HOLD.above(3)), "A sunken ship shouldn't be dry");
        }).thenSucceed();
    }

    /** A turning pump keeps up with a small hole, and once it is patched dries the ship out. */
    @GameTest(template = ARENA, batch = "hull_pumped", timeoutTicks = 1200)
    public static void pumpDriesPatchedHull(GameTestHelper helper) {
        buildHull(helper, true);
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), 0);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(200, () -> {
                    log("Before patching", helper, ship[0]);
                    require(helper, water(helper, ship[0]) > 5, "Should have taken on water");
                    set(helper, ship[0], KEEL, STONE);
                })
                .thenExecuteAfter(60, () -> {
                    int water = water(helper, ship[0]);
                    require(helper, water > 5, "The patch shouldn't have dried the ship out");
                    drive(helper.getLevel(), ship[0].at(helper, MOTOR), 64);
                })
                .thenWaitUntil(() -> helper.assertTrue(water(helper, ship[0]) == 0, "Not pumped dry yet"))
                .thenExecute(() -> {
                    log("Pumped dry", helper, ship[0]);
                    require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry");
                }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_capsized", timeoutTicks = 900)
    public static void capsizedOpenHullFloods(GameTestHelper helper) {
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> capsize(helper, ship[0]))
                .thenExecuteAfter(300, () -> {
                    log("Capsized", helper, ship[0]);
                    double height = height(helper, ship[0], KEEL);
                    require(helper, height < 7, "Should have sunk, but its keel is " + height + " up");
                    require(helper, !isDry(helper, ship[0], HOLD), "A capsized open hull shouldn't stay dry");
                }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_sealed", timeoutTicks = 900)
    public static void capsizedSealedHullStaysDry(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> capsize(helper, ship[0]))
                .thenExecuteAfter(300, () -> {
                    log("Sealed and capsized", helper, ship[0]);
                    require(helper, water(helper, ship[0]) == 0, "A sealed hull shouldn't take on water");
                    require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry");
                    require(helper, height(helper, ship[0], KEEL) > 4, "Should still float");
                }).thenSucceed();
    }

    /** Built in the sea and launched while the server is too busy to survey it, until the sea has closed in around it. */
    @GameTest(template = ARENA, batch = "hull_launched", timeoutTicks = 400)
    public static void lateSurveyBringsNoWater(GameTestHelper helper) {
        buildHull(helper, true);
        BlockPos down = new BlockPos(0, -4, 0);
        fill(helper, LOW.offset(down), HIGH.offset(down), STONE);
        fill(helper, LOW.offset(1, 1, 1).offset(down), HIGH.offset(-1, 0, -1).offset(down), Blocks.AIR.defaultBlockState());
        fill(helper, new BlockPos(1, 11, 1), new BlockPos(38, 14, 38), Blocks.AIR.defaultBlockState());
        helper.setBlock(PUMP.offset(down), SailingRegistry.BILGE_PUMP.get().defaultBlockState());
        // It sinks a little without its air, so it needs a deck to keep the sea from coming in over the rim.
        fill(helper, new BlockPos(LOW.getX(), HIGH.getY(), LOW.getZ()).offset(down), HIGH.offset(down), STONE);
        superGlue(helper, LOW.offset(down), HIGH.offset(down));
        CountDownLatch busy = new CountDownLatch(1);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> {
            for (int i = 0; i < Runtime.getRuntime().availableProcessors() * 2; i++) {
                Util.backgroundExecutor().execute(() -> {
                    try {
                        busy.await(20, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                });
            }
            ship[0] = launch(helper, LOW.offset(down));
        }).thenExecuteAfter(30, () -> {
            require(helper, air(helper, ship[0], down) == 0, "It shouldn't have been surveyed yet");
            busy.countDown();
        }).thenExecuteAfter(10, () -> {
            require(helper, air(helper, ship[0], down) == AIR * 3 / 4, "Wrong amount of air: " + air(helper, ship[0], down));
            int water = pump(helper, ship[0], down).getUpdateTag(helper.getLevel().registryAccess()).getInt("Water");
            require(helper, water == 0, "It was launched dry, but has " + water + " water");
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_instant", timeoutTicks = 600)
    public static void instantFloodingFillsAndDrainsAtOnce(GameTestHelper helper) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.INSTANT);
        buildHull(helper, true);
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), 0);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> {
                    require(helper, water(helper, ship[0]) == 0, "It has no hole yet");
                    set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState());
                })
                .thenExecuteAfter(20, () -> {
                    log("Holed", helper, ship[0]);
                    // Bit by bit that would only have let in one or two.
                    require(helper, water(helper, ship[0]) > 50, "Should have filled up, but has " + water(helper, ship[0]));
                    set(helper, ship[0], KEEL, STONE);
                })
                .thenExecuteAfter(20, () -> {
                    require(helper, water(helper, ship[0]) > 50, "The patch shouldn't have dried the ship out");
                    drive(helper.getLevel(), ship[0].at(helper, MOTOR), 16);
                })
                .thenExecuteAfter(20, () -> {
                    log("Drained", helper, ship[0]);
                    require(helper, water(helper, ship[0]) == 0, "Not dry yet: " + water(helper, ship[0]));
                })
                .thenExecuteAfter(100, () -> require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry"))
                .thenSucceed();
    }

    /** The pump draws a block a second at 8 RPM, and the hole lets in two. At 64 RPM it draws eight. */
    @GameTest(template = ARENA, batch = "hull_instant_pumped", timeoutTicks = 600)
    public static void instantFloodingDependsOnThePump(GameTestHelper helper) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.INSTANT);
        buildHull(helper, true);
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), 64);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(60, () -> {
                    log("Pumping", helper, ship[0]);
                    require(helper, water(helper, ship[0]) == 0, "The pump should keep up");
                    drive(helper.getLevel(), ship[0].at(helper, MOTOR), 8);
                })
                .thenExecuteAfter(20, () -> {
                    log("Too slow", helper, ship[0]);
                    require(helper, water(helper, ship[0]) > 50, "The pump is too slow to keep up");
                }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_unfloodable", timeoutTicks = 600)
    public static void holeLetsNothingInWithFloodingOff(GameTestHelper helper) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.OFF);
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> BlockPos.betweenClosed(KEEL, KEEL.offset(2, 0, 1)).forEach(pos ->
                        set(helper, ship[0], pos, Blocks.AIR.defaultBlockState())))
                .thenExecuteAfter(300, () -> {
                    log("Unfloodable", helper, ship[0]);
                    double height = height(helper, ship[0], KEEL);
                    require(helper, water(helper, ship[0]) == 0, "It shouldn't have taken on water");
                    require(helper, height > 4, "Should still float, but its keel is " + height + " up");
                    require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry");
                }).thenSucceed();
    }

    /** Two holds, one with more holes than the pump can keep up with and one that has been patched. */
    @GameTest(template = ARENA, batch = "hull_instant_holds", timeoutTicks = 600)
    public static void instantPumpSeesToTheHoldItCanDry(GameTestHelper helper) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.INSTANT);
        buildHull(helper, true);
        fill(helper, LOW.offset(5, 1, 1), LOW.offset(5, 4, 7), STONE);
        // It sinks with both holds full, and the sea mustn't come in over the rim of the patched one.
        buildDeck(helper);
        BlockPos patch = LOW.offset(3, 0, 4);
        BlockPos hole = LOW.offset(7, 0, 4);
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), 0);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(60, () -> {
                    set(helper, ship[0], patch, Blocks.AIR.defaultBlockState());
                    set(helper, ship[0], hole, Blocks.AIR.defaultBlockState());
                    set(helper, ship[0], hole.south(), Blocks.AIR.defaultBlockState());
                })
                .thenExecuteAfter(40, () -> {
                    require(helper, !isDry(helper, ship[0], patch.above()), "The first hold should be flooded");
                    require(helper, !isDry(helper, ship[0], hole.above()), "The second hold should be flooded");
                    set(helper, ship[0], patch, STONE);
                    // One block a second, against four.
                    drive(helper.getLevel(), ship[0].at(helper, MOTOR), 8);
                })
                .thenExecuteAfter(40, () -> {
                    log("Two holds", helper, ship[0]);
                    require(helper, isDry(helper, ship[0], patch.above()), "The patched hold should have been dried out");
                    require(helper, !isDry(helper, ship[0], hole.above()), "The other hold is still holed");
                }).thenSucceed();
    }

    @AfterBatch(batch = "hull_instant_holds")
    public static void afterInstantHolds(ServerLevel level) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.GRADUAL);
    }

    @AfterBatch(batch = "hull_instant")
    public static void afterInstant(ServerLevel level) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.GRADUAL);
    }

    @AfterBatch(batch = "hull_instant_pumped")
    public static void afterInstantPumped(ServerLevel level) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.GRADUAL);
    }

    @AfterBatch(batch = "hull_unfloodable")
    public static void afterUnfloodable(ServerLevel level) {
        SailingConfig.FLOODING.set(SailingConfig.Flooding.GRADUAL);
    }

    /** Touching the sea isn't being full of it. */
    @GameTest(template = ARENA, batch = "hull_touching")
    public static void holedHullTouchingTheSeaIsNotFlooded(GameTestHelper helper) {
        fillPool(helper);
        CellBox space = new CellBox(0, 0, 0, 5, 5, 5);
        for (int i = 0; i < 27; i++) {
            space.set(1 + i % 3, 1 + i / 3 % 3, 1 + i / 9);
        }
        AirPocket pocket = new AirPocket(new HullSurvey.Found(space, new BitSet(), new BitSet(), new int[]{3, 2, 3}, true,
                new int[0], new IntArrayList()));
        Vec3 surface = Vec3.atLowerCornerOf(helper.absolutePos(new BlockPos(15, 8, 15))).add(0, 8 / 9.0, 0);
        Pose3d pose = new Pose3d();
        for (double depth : new double[]{0.02, 0.5, 3}) {
            // The air starts a block above the corner of its box.
            pose.position().set(surface.x, surface.y - 1 - depth, surface.z);
            pocket.feelSea(helper.getLevel(), pose);
            require(helper, Math.abs(pocket.submerged() - 9 * depth) < 0.1, "Wrong depth: " + pocket.submerged());
            require(helper, !pocket.isFlooded(), "It is dry at a depth of " + depth);
        }
        pocket.setWater(27);
        require(helper, pocket.isFlooded(), "It is full");
        helper.succeed();
    }

    /** A waterfall isn't the sea, however high it comes from. */
    @GameTest(template = ARENA, batch = "hull_waterfall", timeoutTicks = 400)
    public static void waterfallDoesNotLiftHull(GameTestHelper helper) {
        buildHull(helper, true);
        fill(helper, new BlockPos(1, 1, 1), new BlockPos(38, 9, 38), Blocks.AIR.defaultBlockState());
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            for (int x = LOW.getX() + 1; x < HIGH.getX(); x += 2) {
                for (int z = LOW.getZ() + 1; z < HIGH.getZ(); z += 2) {
                    helper.setBlock(new BlockPos(x, 9, z), Blocks.WATER.defaultBlockState());
                }
            }
            // It takes a while to come down.
        }).thenExecuteAfter(80, () -> {
            CompoundTag saved = pump(helper, ship[0]).saveWithoutMetadata(helper.getLevel().registryAccess());
            AirPocket pocket = copy(helper, pump(helper, ship[0]), pump(helper, ship[0]).getBlockPos(), saved)
                    .rememberedPockets(ship[0].level()).getFirst();
            pocket.feelSea(helper.getLevel(), ship[0].level().logicalPose());
            log("Under waterfalls", helper, ship[0]);
            require(helper, pocket.size() == AIR, "Wrong amount of air: " + pocket.size());
            // Some of it spreads out over the ground as an ordinary shallow flow.
            require(helper, pocket.submerged() < AIR / 10.0, "It takes the waterfalls for a sea: " + pocket.submerged());
        }).thenSucceed();
    }

    /** Only the first of these changes what keeps water out, but the sea would show in the window. */
    @GameTest(template = ARENA, batch = "hull_glazed", timeoutTicks = 400)
    public static void wallSwappedForGlassIsDryInside(GameTestHelper helper) {
        buildHull(helper, true);
        BlockPos window = LOW.offset(5, 1, 0);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, !isDry(helper, ship[0], window), "Nobody can see into a wall");
            set(helper, ship[0], window, Blocks.GLASS.defaultBlockState());
        }).thenExecuteAfter(20, () -> require(helper, isDry(helper, ship[0], window), "The sea shows in the window"))
                .thenSucceed();
    }

    /** Players are told the shape of the hull when it changes, and after that only how much water there is. */
    @GameTest(template = ARENA, batch = "hull_told", timeoutTicks = 600)
    public static void risingWaterDoesNotResendTheHull(GameTestHelper helper) {
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, update(helper, ship[0]).contains("Space"), "Nobody has been told the shape yet");
            require(helper, update(helper, ship[0]).contains("Space"), "Others may ask in the same tick");
        }).thenExecuteAfter(2, () -> {
            require(helper, !update(helper, ship[0]).contains("Space"), "The shape hasn't changed");
            set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(20, () -> require(helper, update(helper, ship[0]).contains("Space"), "There is a hole in it now"))
                .thenExecuteAfter(60, () -> {
                    CompoundTag update = pump(helper, ship[0]).getUpdatePacket().getTag();
                    require(helper, !update.toString().contains("Space"), "The shape hasn't changed since");
                    double water = update.getList("Waters", Tag.TAG_COMPOUND).getCompound(0).getDouble("Water");
                    require(helper, water > 2, "It should tell of the water, but says " + water);
                    require(helper, shown(helper, ship[0]).toString().contains("Space"), "Newcomers need the shape");
                }).thenSucceed();
    }

    private static String update(GameTestHelper helper, Ship ship) {
        return pump(helper, ship).getUpdatePacket().getTag().toString();
    }

    @GameTest(template = ARENA, batch = "hull_clicked")
    public static void clickingWithAnItemUsesTheItem(GameTestHelper helper) {
        BlockPos pos = new BlockPos(5, 2, 5);
        helper.setBlock(pos, SailingRegistry.BILGE_PUMP.get().defaultBlockState());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos at = helper.absolutePos(pos);
        BlockHitResult hit = new BlockHitResult(at.getCenter(), Direction.UP, at, false);
        require(helper, helper.getBlockState(pos).useWithoutItem(helper.getLevel(), player, hit).consumesAction(),
                "An empty hand should ask how the hull is");
        player.setItemInHand(InteractionHand.MAIN_HAND, AllBlocks.SHAFT.asStack());
        require(helper, !helper.getBlockState(pos).useWithoutItem(helper.getLevel(), player, hit).consumesAction(),
                "The shaft should get its turn");
        helper.succeed();
    }

    /** Doors change without telling their neighbours, and an open one in the side of a ship is a hole. */
    @GameTest(template = ARENA, batch = "hull_door", timeoutTicks = 600)
    public static void openDoorLetsWaterIn(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        BlockPos door = new BlockPos(LOW.getX(), LOW.getY() + 1, LOW.getZ() + 4);
        BlockState shut = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        helper.setBlock(door, Blocks.AIR.defaultBlockState());
        helper.setBlock(door.above(), Blocks.AIR.defaultBlockState());
        helper.getLevel().setBlock(helper.absolutePos(door), shut, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.getLevel().setBlock(helper.absolutePos(door.above()), shut.setValue(DoorBlock.HALF,
                DoubleBlockHalf.UPPER),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            log("Door shut", helper, ship[0]);
            require(helper, water(helper, ship[0]) == 0, "A shut door should keep the water out");
            BlockPos at = ship[0].at(helper, door);
            BlockState state = helper.getLevel().getBlockState(at);
            ((DoorBlock) state.getBlock()).setOpen(null, helper.getLevel(), state, at, true);
        }).thenExecuteAfter(100, () -> {
            log("Door open", helper, ship[0]);
            require(helper, water(helper, ship[0]) > 5, "An open door should let water in");
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_hatch", timeoutTicks = 600)
    public static void openHatchLetsWaterIn(GameTestHelper helper) {
        buildHull(helper, true);
        BlockState shut = Blocks.IRON_TRAPDOOR.defaultBlockState();
        helper.setBlock(KEEL, shut);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, air(helper, ship[0]) == AIR, "Wrong amount of air: " + air(helper, ship[0]));
            require(helper, water(helper, ship[0]) == 0, "A shut hatch should keep the water out");
            set(helper, ship[0], KEEL, shut.setValue(BlockStateProperties.OPEN, true));
        }).thenExecuteAfter(100, () ->
                require(helper, water(helper, ship[0]) > 5, "An open hatch should let water in")).thenSucceed();
    }

    /** In the side of a ship it is the other way round: a trapdoor that stands upright covers the hole. */
    @GameTest(template = ARENA, batch = "hull_porthole", timeoutTicks = 600)
    public static void trapdoorLyingInPortholeLetsWaterIn(GameTestHelper helper) {
        buildHull(helper, true);
        BlockPos porthole = LOW.offset(0, 1, 4);
        BlockState upright = Blocks.OAK_TRAPDOOR.defaultBlockState()
                .setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST)
                .setValue(BlockStateProperties.OPEN, true);
        helper.setBlock(porthole, upright);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, water(helper, ship[0]) == 0, "An upright trapdoor should keep the water out");
            set(helper, ship[0], porthole, upright.setValue(BlockStateProperties.OPEN, false));
        }).thenExecuteAfter(100, () ->
                require(helper, water(helper, ship[0]) > 5, "Water should run over a trapdoor lying flat")).thenSucceed();
    }

    /** Whatever lets a fan's air through has to let water through, whichever way it is going. */
    @GameTest(template = ARENA, batch = "hull_watertight")
    public static void blocksThatPassAirLeak(GameTestHelper helper) {
        BlockPos pos = new BlockPos(5, 5, 5);
        Watertight watertight = new Watertight(helper.getLevel());
        List<String> wrong = new ArrayList<>();
        int compared = 0;
        for (Block block : BuiltInRegistries.BLOCK) {
            for (BlockState state : block.getStateDefinition().getPossibleStates()) {
                // Only the rule matters, so without telling neighbours or letting the block react.
                if (state.hasBlockEntity() || block instanceof FallingBlock) {
                    continue;
                }
                helper.getLevel().setBlock(helper.absolutePos(pos), state, Block.UPDATE_KNOWN_SHAPE);
                if (helper.getBlockState(pos) != state) {
                    continue;
                }
                compared++;
                int closed = watertight.closedAxes(state, helper.absolutePos(pos));
                for (Direction way : Direction.values()) {
                    int axis = way.getAxis() == Axis.X ? HullShape.X : way.getAxis() == Axis.Y ? HullShape.Y : HullShape.Z;
                    boolean passesAir = AirCurrent.getFlowLimit(helper.getLevel(),
                            helper.absolutePos(pos.relative(way.getOpposite())), 1, way) >= 1;
                    if (passesAir && (closed & axis) != 0) {
                        wrong.add(way + " " + state);
                    }
                }
            }
        }
        helper.setBlock(pos, Blocks.AIR);
        SableSailing.LOGGER.info("Compared {} block states with Create's fans, {} differ", compared, wrong.size());
        require(helper, wrong.isEmpty(), wrong.size() + " differ, such as " + wrong.stream().limit(5).toList());

        requireClosed(helper, Blocks.BARREL.defaultBlockState().setValue(BlockStateProperties.OPEN, true), HullShape.ALL);
        requireClosed(helper, Blocks.OAK_TRAPDOOR.defaultBlockState(), HullShape.Y);
        for (Block door : List.of(Blocks.OAK_DOOR, AllBlocks.COPPER_DOOR.get(), AllBlocks.TRAIN_DOOR.get())) {
            BlockState shut = door.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
            requireClosed(helper, shut, HullShape.X);
            int open = watertight.closedAxes(shut.setValue(DoorBlock.OPEN, true), helper.absolutePos(pos));
            require(helper, (open & HullShape.X) == 0, "Closed when open: " + door);
        }
        requireClosed(helper, Blocks.OAK_FENCE_GATE.defaultBlockState(), 0);
        requireClosed(helper, Blocks.OAK_LEAVES.defaultBlockState(), 0);
        requireClosed(helper, Blocks.GLASS.defaultBlockState(), HullShape.ALL);
        helper.succeed();
    }

    private static void requireClosed(GameTestHelper helper, BlockState state, int axes) {
        int closed = new Watertight(helper.getLevel()).closedAxes(state, helper.absolutePos(BlockPos.ZERO));
        require(helper, closed == axes, state + " is closed along " + closed + ", not " + axes);
    }

    /** A wide ship has far more openings along its rim than are looked at in a tick. */
    @GameTest(template = ARENA, batch = "hull_wide", timeoutTicks = 600)
    public static void holeInWideHullFloods(GameTestHelper helper) {
        fillPool(helper);
        BlockPos low = new BlockPos(8, 10, 10);
        BlockPos high = new BlockPos(31, 14, 29);
        fill(helper, low, high, STONE);
        fill(helper, low.offset(1, 1, 1), high.offset(-1, 0, -1), Blocks.AIR.defaultBlockState());
        helper.setBlock(PUMP, SailingRegistry.BILGE_PUMP.get().defaultBlockState());
        superGlue(helper, low, high);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper, low)).thenExecuteAfter(100, () -> {
            require(helper, water(helper, ship[0]) == 0, "It shouldn't have taken on water yet");
            set(helper, ship[0], new BlockPos(20, 10, 19), Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(200, () -> {
            int water = water(helper, ship[0]);
            require(helper, water > 10, "Should be flooding, but has only taken on " + water);
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_cargo", timeoutTicks = 600)
    public static void clearingCargoBringsNoWater(GameTestHelper helper) {
        buildHull(helper, true);
        fill(helper, HOLD, HOLD.offset(2, 1, 1), STONE);
        superGlue(helper, LOW, HIGH);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () ->
                BlockPos.betweenClosed(HOLD, HOLD.offset(2, 1, 1)).forEach(pos ->
                        set(helper, ship[0], pos, Blocks.AIR.defaultBlockState()))
        ).thenExecuteAfter(60, () -> {
            require(helper, air(helper, ship[0]) == AIR, "Wrong amount of air: " + air(helper, ship[0]));
            require(helper, water(helper, ship[0]) == 0, "Took on " + water(helper, ship[0]) + " for no reason");
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "hull_pool", timeoutTicks = 600)
    public static void poolStaysWet(GameTestHelper helper) {
        buildHull(helper, true);
        fill(helper, HOLD.offset(-1, 0, -1), HOLD.offset(1, 0, 1), STONE);
        helper.setBlock(HOLD, Blocks.WATER);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> {
            ship[0] = launchHull(helper);
            // Not everything brings water along when it makes a ship.
            set(helper, ship[0], HOLD, Blocks.WATER.defaultBlockState());
        }).thenExecuteAfter(100, () -> {
            require(helper, air(helper, ship[0]) == AIR - 9, "Wrong amount of air: " + air(helper, ship[0]));
            require(helper, !isDry(helper, ship[0], HOLD), "The pool isn't wet");
            require(helper, isDry(helper, ship[0], HOLD.offset(3, 0, 0)), "The hold isn't dry");
        }).thenSucceed();
    }

    /** What the pump saves is enough to carry on from, even if the pump or the ship's blocks have been moved by then. */
    @GameTest(template = ARENA, batch = "hull_saved", timeoutTicks = 600)
    public static void savedHullKeepsItsWater(GameTestHelper helper) {
        buildHull(helper, true);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(200, () -> {
                    BilgePumpBlockEntity pump = pump(helper, ship[0]);
                    CompoundTag saved = pump.saveWithoutMetadata(helper.getLevel().registryAccess());
                    ServerSubLevel on = ship[0].level();
                    // As if a piston had pushed it along the ship.
                    BilgePumpBlockEntity moved = copy(helper, pump, pump.getBlockPos().offset(3, 1, 2), saved);
                    AirPocket pocket = moved.rememberedPockets(on).getFirst();
                    BlockPos hold = ship[0].at(helper, HOLD);
                    require(helper, pocket.size() == AIR, "Saved pocket is " + pocket.size());
                    require(helper, Math.abs(pocket.water() - water(helper, ship[0])) < 3, "Saved water is " + pocket.water());
                    require(helper, pocket.space().get(hold.getX(), hold.getY(), hold.getZ()), "The hold isn't in it");
                    // As if it had come from some other ship.
                    saved.putUUID("Ship", UUID.randomUUID());
                    require(helper, copy(helper, pump, pump.getBlockPos(), saved).rememberedPockets(on).isEmpty(),
                            "It shouldn't remember another ship's pockets");
                    // As Sable does when the ship is loaded somewhere else.
                    BlockPos shift = new BlockPos(1000, 10, -500);
                    AirPocket loaded = AirPocket.read(pocket.write(BlockPos.ZERO), shift);
                    require(helper, loaded.space().minX == pocket.space().minX + 1000 && loaded.size() == AIR,
                            "Not moved along with the ship");
                }).thenSucceed();
    }

    private static BilgePumpBlockEntity copy(GameTestHelper helper, BilgePumpBlockEntity pump, BlockPos pos,
            CompoundTag saved) {
        BilgePumpBlockEntity copy = new BilgePumpBlockEntity(pos, pump.getBlockState());
        copy.loadWithComponents(saved, helper.getLevel().registryAccess());
        return copy;
    }
}
