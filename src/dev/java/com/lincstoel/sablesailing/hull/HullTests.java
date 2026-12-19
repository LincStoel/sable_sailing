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
import dev.ryanhcode.sable.Sable;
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
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.common.NeoForgeMod;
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

    static void fillPool(GameTestHelper helper) {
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
                    requireFlow(helper, ship[0], SailingConfig.FLOOD_RATE.get());
                    set(helper, ship[0], KEEL, STONE);
                })
                .thenExecuteAfter(60, () -> {
                    int water = water(helper, ship[0]);
                    require(helper, water > 5, "The patch shouldn't have dried the ship out");
                    requireFlow(helper, ship[0], 0);
                    drive(helper.getLevel(), ship[0].at(helper, MOTOR), 64);
                })
                .thenExecuteAfter(25, () -> requireFlow(helper, ship[0], -SailingConfig.PUMP_RATE.get() / 4))
                .thenWaitUntil(() -> helper.assertTrue(water(helper, ship[0]) == 0, "Not pumped dry yet"))
                .thenExecute(() -> {
                    log("Pumped dry", helper, ship[0]);
                    require(helper, isDry(helper, ship[0], HOLD), "The hold isn't dry");
                })
                .thenExecuteAfter(25, () -> requireFlow(helper, ship[0], 0)).thenSucceed();
    }

    /** Checks how fast players are told that the water is rising, in blocks per second. */
    private static void requireFlow(GameTestHelper helper, Ship ship, double flow) {
        float told = shown(helper, ship).getFloat("Flow");
        require(helper, Math.abs(told - flow) < 0.01, "The water should rise at " + flow + ", but players are told " + told);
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
                new IntArrayList()));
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
            // Which columns that looked at depends on just where the ship lies, so this looks at them all.
            Sea sea = new Sea(helper.getLevel());
            for (BlockPos pos : BlockPos.betweenClosed(LOW.atY(6), HIGH.atY(6))) {
                double height = sea.heightNear(middleOf(helper, pos), 3.5);
                require(helper, height == Double.NEGATIVE_INFINITY, "It takes the waterfall at " + pos + " for a sea");
            }
        }).thenSucceed();
    }

    /** The sea is still the sea where some of it is falling, such as into a gap that has just been made in it. */
    @GameTest(template = ARENA, batch = "hull_falling")
    public static void fallingWaterInSeaIsSea(GameTestHelper helper) {
        fillPool(helper);
        BlockPos top = new BlockPos(20, 8, 20);
        BlockState falling = Blocks.WATER.defaultBlockState().setValue(BlockStateProperties.LEVEL, 8);
        fill(helper, top.below(3), top, falling);
        require(helper, helper.getBlockState(top) == falling, "The water isn't falling");
        double height = new Sea(helper.getLevel()).heightNear(middleOf(helper, top), 2)
                - helper.absolutePos(BlockPos.ZERO).getY();
        require(helper, height > 8.5 && height < 9, "The sea is " + height + " high, not just under 9");
        helper.succeed();
    }

    private static Vector3d middleOf(GameTestHelper helper, BlockPos pos) {
        Vec3 middle = helper.absolutePos(pos).getCenter();
        return new Vector3d(middle.x, middle.y, middle.z);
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

    /** A tank right on top of the pump gets what a Mechanical Pump would give it, but only while there is water to draw. */
    @GameTest(template = ARENA, batch = "hull_tank", timeoutTicks = 600)
    public static void drainedWaterGoesIntoTank(GameTestHelper helper) {
        buildPumpedHull(helper, 64);
        BlockPos tank = PUMP.above();
        helper.setBlock(tank, AllBlocks.FLUID_TANK.getDefaultState());
        Ship[] ship = new Ship[1];
        int[] before = new int[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, stored(helper, ship[0], tank) == 0, "There was no water in the ship to pump");
            set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(40, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () -> {
            int gained = stored(helper, ship[0], tank) - before[0];
            require(helper, gained == 20 * 64 / 2, "The tank should get 32 mB a tick, but got " + gained + " in 20");
            set(helper, ship[0], KEEL, STONE);
        }).thenExecuteAfter(40, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () ->
                require(helper, stored(helper, ship[0], tank) == before[0], "The ship is dry again")).thenSucceed();
    }

    /** The same through pipes, which lose their pressure whenever something about them changes. */
    @GameTest(template = ARENA, batch = "hull_pipes", timeoutTicks = 900)
    public static void drainedWaterGoesAlongPipes(GameTestHelper helper) {
        buildPumpedHull(helper, 64);
        BlockPos pipe = PUMP.above();
        BlockPos tank = pipe.east(2);
        helper.setBlock(tank, AllBlocks.FLUID_TANK.getDefaultState());
        for (BlockPos pos : new BlockPos[]{pipe, pipe.east(), pipe}) {
            helper.setBlock(pos, pipeAt(helper.getLevel(), helper.absolutePos(pos)));
        }
        require(helper, helper.getBlockState(pipe).getValue(BlockStateProperties.DOWN), "The pipe isn't joined to the pump");
        Ship[] ship = new Ship[1];
        int[] before = new int[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, stored(helper, ship[0], tank) == 0, "There was no water in the ship to pump");
            // The sea keeps coming in, so there is always something to pump.
            BlockPos.betweenClosed(KEEL, KEEL.east()).forEach(pos ->
                    set(helper, ship[0], pos, Blocks.AIR.defaultBlockState()));
        }).thenExecuteAfter(60, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () -> {
            requireGain(helper, stored(helper, ship[0], tank) - before[0], 20 * 64 / 2);
            set(helper, ship[0], pipe, Blocks.AIR.defaultBlockState());
        }).thenExecuteAfter(20, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () -> {
            requireGain(helper, stored(helper, ship[0], tank) - before[0], 0);
            BlockPos at = ship[0].at(helper, pipe);
            helper.getLevel().setBlockAndUpdate(at, pipeAt(helper.getLevel(), at));
        }).thenExecuteAfter(60, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () -> {
            requireGain(helper, stored(helper, ship[0], tank) - before[0], 20 * 64 / 2);
            drive(helper.getLevel(), ship[0].at(helper, MOTOR), 32);
        }).thenExecuteAfter(60, () -> before[0] = stored(helper, ship[0], tank)).thenExecuteAfter(20, () ->
                requireGain(helper, stored(helper, ship[0], tank) - before[0], 20 * 32 / 2)).thenSucceed();
    }

    private static void buildPumpedHull(GameTestHelper helper, int speed) {
        buildHull(helper, true);
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), speed);
    }

    private static BlockState pipeAt(Level level, BlockPos pos) {
        return AllBlocks.FLUID_PIPE.get().updateBlockState(AllBlocks.FLUID_PIPE.getDefaultState(), Direction.UP, null,
                level, pos);
    }

    private static int stored(GameTestHelper helper, Ship ship, BlockPos tank) {
        return helper.getLevel().getCapability(Capabilities.FluidHandler.BLOCK, ship.at(helper, tank), null)
                .getFluidInTank(0).getAmount();
    }

    private static void requireGain(GameTestHelper helper, int gained, int expected) {
        require(helper, gained == expected, "The tank should have got " + expected + " mB, but got " + gained);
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

    /** Water that has got in below deck stays there, whether the hatch in the deck is open or shut. */
    @GameTest(template = ARENA, batch = "hull_below_deck", timeoutTicks = 1200)
    public static void shutHatchKeepsWaterBelowDeck(GameTestHelper helper) {
        buildHull(helper, true);
        fill(helper, LOW.offset(1, 3, 1), HIGH.offset(-1, -1, -1), Blocks.OAK_PLANKS.defaultBlockState());
        BlockPos hatch = HOLD.above(2);
        BlockState shut = Blocks.OAK_TRAPDOOR.defaultBlockState();
        BlockState open = shut.setValue(BlockStateProperties.OPEN, true);
        helper.setBlock(hatch, open);
        superGlue(helper, LOW, HIGH);
        Ship[] ship = new Ship[1];
        double[] before = new double[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> set(helper, ship[0], KEEL, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(200, () -> set(helper, ship[0], KEEL, STONE))
                .thenExecuteAfter(40, () -> {
                    log("Hatch open", helper, ship[0]);
                    require(helper, waters(helper, ship[0]).size() == 1, "An open hatch should make it all one space");
                    before[0] = waters(helper, ship[0]).getFirst();
                    require(helper, before[0] > 5, "Should have taken on water");
                    set(helper, ship[0], hatch, shut);
                })
                .thenExecuteAfter(40, () -> {
                    log("Hatch shut", helper, ship[0]);
                    List<Double> waters = waters(helper, ship[0]);
                    require(helper, waters.size() == 2, "A shut hatch should make two holds");
                    require(helper, waters.getFirst() == 0, "There is " + waters.getFirst() + " on deck");
                    require(helper, Math.abs(waters.getLast() - before[0]) < 0.01,
                            "There was " + before[0] + " below deck, and now " + waters.getLast());
                    set(helper, ship[0], hatch, open);
                })
                .thenExecuteAfter(40, () -> {
                    List<Double> waters = waters(helper, ship[0]);
                    require(helper, waters.size() == 1 && Math.abs(waters.getFirst() - before[0]) < 0.01,
                            "There was " + before[0] + ", and now " + waters);
                }).thenSucceed();
    }

    /** A door between a hold that is taking on water and a dry one lets it through, but only while it is open. */
    @GameTest(template = ARENA, batch = "hull_inner_door", timeoutTicks = 1200)
    public static void innerDoorLetsFloodThroughWhileOpen(GameTestHelper helper) {
        buildHull(helper, true);
        BlockPos wall = LOW.offset(6, 1, 1);
        fill(helper, wall, wall.offset(0, 3, 6), STONE);
        buildDeck(helper);
        BlockPos door = wall.offset(0, 0, 3);
        BlockPos hole = LOW.offset(8, 0, 4);
        superGlue(helper, LOW, HIGH);
        Ship[] ship = new Ship[1];
        double[] before = new double[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper))
                .thenExecuteAfter(100, () -> set(helper, ship[0], hole, Blocks.AIR.defaultBlockState()))
                .thenExecuteAfter(100, () -> {
                    log("Inner door shut", helper, ship[0]);
                    List<Double> waters = waters(helper, ship[0]);
                    require(helper, waters.size() == 2 && waters.getFirst() == 0 && waters.getLast() > 3,
                            "Only the holed one should have taken on water: " + waters);
                    set(helper, ship[0], door, Blocks.AIR.defaultBlockState());
                })
                .thenExecuteAfter(20, () -> {
                    log("Inner door open", helper, ship[0]);
                    require(helper, waters(helper, ship[0]).size() == 1, "It should all be one: " + waters(helper, ship[0]));
                    set(helper, ship[0], door, STONE);
                })
                .thenExecuteAfter(20, () -> {
                    List<Double> waters = waters(helper, ship[0]);
                    require(helper, waters.size() == 2 && waters.getFirst() > 1, "Both should have some: " + waters);
                    before[0] = waters.stream().mapToDouble(Double::doubleValue).sum();
                })
                .thenExecuteAfter(60, () -> {
                    log("Inner door shut again", helper, ship[0]);
                    List<Double> waters = waters(helper, ship[0]);
                    double gained = waters.stream().mapToDouble(Double::doubleValue).sum() - before[0];
                    double expected = SailingConfig.FLOOD_RATE.get() * 3;
                    require(helper, Math.abs(gained - expected) < 1, "Should take on " + expected + ", not " + gained);
                }).thenSucceed();
    }

    /** Feet, eyes and swimming, in water that comes to their knees, over their heads, and not into the next hold at all. */
    @GameTest(template = ARENA, batch = "hull_swim", timeoutTicks = 600)
    public static void floodedHoldIsSwumIn(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            AirPocket pocket = ShipHull.waterAt(helper.getLevel(), inWorld(helper, ship[0], HOLD)) == null
                    ? hull(helper, ship[0]).pockets().getFirst() : null;
            require(helper, pocket != null, "The hold should be dry to begin with");
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setPos(inWorld(helper, ship[0], HOLD).subtract(0, 0.5, 0));
            player.baseTick();
            require(helper, !player.isInWater(), "Wet in a dry hold");

            // Half a block, in a layer that Sable takes to be dry.
            pocket.setWater(0.5 * 63);
            player.baseTick();
            require(helper, player.isInWater(), "Dry in water up to the knees");
            double depth = player.getFluidTypeHeight(NeoForgeMod.WATER_TYPE.value());
            require(helper, Math.abs(depth - 0.5) < 0.05, "Half a block of water is " + depth + " deep");
            require(helper, Sable.HELPER.getTrackingSubLevel(player) == ship[0].level(), "The ship would leave them behind");
            player.setSprinting(true);
            player.baseTick();
            require(helper, !player.isSwimming() && !player.isUnderWater(), "Under water that comes to the knees");

            // To the middle of the third layer, so their eyes are in a full one and then in one that isn't.
            pocket.setWater(2.5 * 63);
            for (double up : new double[]{0, 0.8}) {
                player.setSwimming(false);
                player.setPos(inWorld(helper, ship[0], HOLD).add(0, up - 0.5, 0));
                for (int i = 0; i < 3; i++) {
                    player.baseTick();
                }
                require(helper, player.isUnderWater(), "Not under water at " + up);
                require(helper, player.isSwimming(), "Can't swim at " + up);
            }
            player.setPos(inWorld(helper, ship[0], HOLD).add(0, 1.5, 0));
            player.baseTick();
            player.baseTick();
            require(helper, player.isSwimming() && !player.isUnderWater(), "Should still swim with their head out");
            player.setPos(inWorld(helper, ship[0], HOLD).add(0, 2.2, 0));
            player.baseTick();
            require(helper, !player.isInWater() && !player.isSwimming(), "Swimming above the water");
            player.discard();
        }).thenSucceed();
    }

    /** The water comes right up to a shut door, but not through it, whichever side of its block the door is on. */
    @GameTest(template = ARENA, batch = "hull_door_water", timeoutTicks = 600)
    public static void waterReachesShutDoor(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        BlockPos doorway = HOLD.east();
        BlockPos.betweenClosed(new BlockPos(doorway.getX(), LOW.getY() + 1, LOW.getZ() + 1),
                new BlockPos(doorway.getX(), HIGH.getY() - 1, HIGH.getZ() - 1)).forEach(pos -> helper.setBlock(pos, STONE));
        // Shut, it is along the west side of its block.
        BlockState door = Blocks.IRON_DOOR.defaultBlockState().setValue(DoorBlock.FACING, Direction.EAST);
        helper.getLevel().setBlock(helper.absolutePos(doorway), door, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        helper.getLevel().setBlock(helper.absolutePos(doorway.above()), door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER),
                Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            List<AirPocket> pockets = hull(helper, ship[0]).pockets();
            require(helper, pockets.size() == 2, "The door should make two holds, not " + pockets.size());
            Vec3 before = inWorld(helper, ship[0], doorway);
            for (AirPocket pocket : pockets) {
                BlockPos east = ship[0].at(helper, doorway.east());
                boolean inFront = pocket.space().get(east.getX(), east.getY(), east.getZ());
                pockets.forEach(other -> other.setWater(0));
                pocket.setWater(pocket.waterUpTo(1.8));
                HullWater water = ShipHull.waterAt(helper.getLevel(), before);
                require(helper, inFront == (water != null), inFront ? "Dry in front of the door" : "Wet behind the door");
                require(helper, water == null || Math.abs(water.depth() - 0.3) < 0.05, "Not as deep as the rest: " + water);
            }
        }).thenSucceed();
    }

    /** The room above the slabs of a floor isn't part of the hold, but the first bit of water in there fills it up. */
    @GameTest(template = ARENA, batch = "hull_slab_water", timeoutTicks = 600)
    public static void waterReachesSlabFloor(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        fill(helper, KEEL.offset(-1, 0, -1), KEEL.offset(1, 0, 1), Blocks.STONE_BRICK_SLAB.defaultBlockState());
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            AirPocket pocket = hull(helper, ship[0]).pockets().getFirst();
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.setPos(inWorld(helper, ship[0], KEEL));
            player.baseTick();
            require(helper, pocket.water() == 0 && !player.isInWater(), "Wet on a dry floor");
            pocket.setWater(pocket.waterUpTo(1.1));
            player.baseTick();
            double depth = player.getFluidTypeHeight(NeoForgeMod.WATER_TYPE.value());
            require(helper, Math.abs(depth - 0.6) < 0.05, "The water on the slabs is " + depth + " deep");
            require(helper, ShipHull.waterAt(helper.getLevel(), inWorld(helper, ship[0], KEEL).subtract(0, 0.3, 0)) == null,
                    "Water inside a slab");
            player.discard();
        }).thenSucceed();
    }

    /** Things drift up to the top of the water, which is nowhere near the top of the sea around the ship. */
    @GameTest(template = ARENA, batch = "hull_float", timeoutTicks = 600)
    public static void thingsFloatInFloodedHold(GameTestHelper helper) {
        buildHull(helper, true);
        buildDeck(helper);
        Ship[] ship = new Ship[1];
        ItemEntity[] item = new ItemEntity[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            hull(helper, ship[0]).pockets().getFirst().setWater(1.5 * 63);
            Vec3 at = inWorld(helper, ship[0], HOLD);
            item[0] = new ItemEntity(helper.getLevel(), at.x, at.y, at.z, new ItemStack(Items.STICK), 0, 0, 0);
            helper.getLevel().addFreshEntity(item[0]);
        }).thenExecuteAfter(150, () -> {
            double height = item[0].getY() - inWorld(helper, ship[0], HOLD).y + 0.5;
            SableSailing.LOGGER.info("The stick floats {} above the floor", height);
            require(helper, height > 1.1 && height < 1.7, "The stick is " + height + " above the floor");
        }).thenSucceed();
    }

    private static ShipHull hull(GameTestHelper helper, Ship ship) {
        return ShipHull.tick(ship.level(), pump(helper, ship));
    }

    /** To players it takes water a moment to run through a door that has been opened, but then it is where the server says. */
    @GameTest(template = ARENA, batch = "hull_flow")
    public static void waterIsShownRunningThroughDoor(GameTestHelper helper) {
        CellBox left = new CellBox(0, 0, 0, 5, 5, 5);
        CellBox right = new CellBox(4, 0, 0, 5, 5, 5);
        CellBox both = new CellBox(0, 0, 0, 9, 5, 5);
        for (int i = 0; i < 27; i++) {
            left.set(1 + i % 3, 1 + i / 3 % 3, 1 + i / 9);
            right.set(5 + i % 3, 1 + i / 3 % 3, 1 + i / 9);
        }
        both.add(left);
        both.add(right);
        both.set(4, 1, 2);
        both.set(4, 2, 2);
        AirPocket flooded = pocketOf(left);
        flooded.setWater(18);
        AirPocket whole = pocketOf(both);
        whole.setWater(18);
        ShownPocket from = new ShownPocket(flooded);
        ShownPocket to = new ShownPocket(pocketOf(right));
        WaterFlow flow = WaterFlow.into(whole, List.of(from, to));
        int ticks = 0;
        boolean done = false;
        while (!done) {
            done = flow.tick();
            List<double[]> quads = new ArrayList<>();
            flow.draw(1, (block, flowing, corners) -> quads.add(corners));
            require(helper, quads.size() == 1, "The doorway should have one sheet of water, not " + quads.size());
            for (int i = 0; i < 20; i += 5) {
                double height = quads.getFirst()[i + 1];
                double expected = quads.getFirst()[i] == 0 ? from.surfaceY(1) - 1 : Math.max(to.surfaceY(1) - 1, 0);
                require(helper, Math.abs(height - expected) < 1e-6,
                        "The water in the doorway is at " + height + " next to water at " + expected);
            }
            require(helper, ticks++ < 200, "The water never finds its level");
        }
        SableSailing.LOGGER.info("The water took {} ticks to find its level", ticks);
        require(helper, ticks > 20, "That took only " + ticks + " ticks");
        require(helper, Math.abs(from.surfaceY(1) - to.surfaceY(1)) < 0.07, "It isn't level");
        helper.succeed();
    }

    private static AirPocket pocketOf(CellBox space) {
        return new AirPocket(new HullSurvey.Found(space, new BitSet(), new BitSet(), new int[0], false, new IntArrayList()));
    }

    /** How much water there is in each of a ship's pockets, from least to most. */
    private static List<Double> waters(GameTestHelper helper, Ship ship) {
        return shown(helper, ship).getList("Pockets", Tag.TAG_COMPOUND).stream()
                .map(pocket -> ((CompoundTag) pocket).getDouble("Water")).sorted().toList();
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

    /** Which blocks next to each other leave no way through between them, going by the shapes they really have. */
    @GameTest(template = ARENA, batch = "hull_fit")
    public static void slabsAndStairsFitTogether(GameTestHelper helper) {
        BlockState bottom = Blocks.OAK_SLAB.defaultBlockState();
        BlockState top = bottom.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        BlockState stairs = Blocks.OAK_STAIRS.defaultBlockState().setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.EAST);
        BlockState upsideDown = stairs.setValue(BlockStateProperties.HALF, Half.TOP);
        BlockState turned = stairs.setValue(BlockStateProperties.HORIZONTAL_FACING, Direction.WEST);
        for (Axis axis : List.of(Axis.X, Axis.Z)) {
            requireShut(helper, bottom, top, axis, true);
            requireShut(helper, top, bottom, axis, true);
            requireShut(helper, bottom, bottom, axis, false);
            requireShut(helper, top, top, axis, false);
            requireShut(helper, top, Blocks.AIR.defaultBlockState(), axis, false);
            requireShut(helper, top, Blocks.OAK_FENCE.defaultBlockState(), axis, false);
        }
        // Along Z these stairs are open on the west side, above or below.
        requireShut(helper, stairs, top, Axis.Z, true);
        requireShut(helper, stairs, bottom, Axis.Z, false);
        requireShut(helper, upsideDown, bottom, Axis.Z, true);
        requireShut(helper, stairs, stairs, Axis.Z, false);
        requireShut(helper, stairs, turned, Axis.Z, true);
        requireShut(helper, stairs, upsideDown, Axis.Z, true);
        helper.succeed();
    }

    private static void requireShut(GameTestHelper helper, BlockState first, BlockState second, Axis axis, boolean shut) {
        Watertight watertight = new Watertight(helper.getLevel());
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        HullShape shape = new HullShape(new CellBox(0, 0, 0, 2, 2, 2));
        int next = axis == Axis.X ? shape.solid.index(1, 0, 0) : shape.solid.index(0, 0, 1);
        shape.close(0, watertight.closedAxes(first, pos));
        shape.fill(0, watertight.filledQuarters(first, pos));
        shape.close(next, watertight.closedAxes(second, pos));
        shape.fill(next, watertight.filledQuarters(second, pos));
        int along = axis == Axis.X ? HullShape.X : HullShape.Z;
        require(helper, shape.isShut(0, next, along) == shut && shape.isShut(next, 0, along) == shut,
                first + " and " + second + (shut ? " leak along " : " don't leak along ") + axis);
    }

    /** A side of slabs two blocks thick keeps the sea out, until one of them is swapped for the other half. */
    @GameTest(template = ARENA, batch = "hull_slab_side", timeoutTicks = 600)
    public static void sideOfSlabsKeepsWaterOut(GameTestHelper helper) {
        buildHull(helper, true);
        BlockState bottom = Blocks.STONE_BRICK_SLAB.defaultBlockState();
        BlockState top = bottom.setValue(BlockStateProperties.SLAB_TYPE, SlabType.TOP);
        BlockPos outer = LOW.offset(5, 1, 0);
        fill(helper, outer.offset(-1, 0, 1), outer.offset(1, 0, 1), STONE);
        helper.setBlock(outer, top);
        helper.setBlock(outer.south(), bottom);
        superGlue(helper, LOW, HIGH);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launchHull(helper)).thenExecuteAfter(100, () -> {
            require(helper, air(helper, ship[0]) == AIR - 2, "Wrong amount of air: " + air(helper, ship[0]));
            require(helper, water(helper, ship[0]) == 0, "Took on " + water(helper, ship[0]) + " through the slabs");
            set(helper, ship[0], outer, bottom);
        }).thenExecuteAfter(100, () ->
                require(helper, water(helper, ship[0]) > 5, "Water should run over two bottom slabs")).thenSucceed();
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
