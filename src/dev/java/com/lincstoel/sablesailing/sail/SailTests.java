package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlock;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlockEntity;
import com.lincstoel.sablesailing.mixin.KineticEffectHandlerAccessor;
import com.lincstoel.sablesailing.wind.Wind;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllEntityTypes;
import com.simibubi.create.content.contraptions.AssemblyException;
import com.simibubi.create.content.contraptions.ControlledContraptionEntity;
import com.simibubi.create.content.contraptions.bearing.MechanicalBearingBlockEntity;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import com.simibubi.create.content.kinetics.base.DirectionalAxisKineticBlock;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.motor.CreativeMotorBlock;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.blockEntity.behaviour.scrollValue.ScrollValueBehaviour;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.storage.SubLevelRemovalReason;
import java.lang.reflect.Field;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.advancements.critereon.InventoryChangeTrigger;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestSequence;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.fml.util.ObfuscationReflectionHelper;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.apache.commons.lang3.function.TriConsumer;
import org.joml.Vector3d;

/** A sail 5 wide and 4 tall hangs below a winch, in an empty arena or on a ship made the Physics Assembler's way. */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class SailTests {
    private static final String ARENA = "arena";
    private static final BlockPos WINCH = new BlockPos(20, 15, 20);
    private static final BlockPos MOTOR = WINCH.west();
    private static final BlockPos TOP_LEFT = WINCH.offset(-2, -1, 0);
    private static final BlockPos BOTTOM_RIGHT = WINCH.offset(2, -4, 0);
    private static final int SAIL_SIZE = 20;
    private static final int FAST = 256;

    // Building

    private static BlockState sail() {
        return AllBlocks.SAIL.getDefaultState().setValue(SailBlock.FACING, Direction.NORTH);
    }

    public static void fill(GameTestHelper helper, BlockPos from, BlockPos to, BlockState state) {
        BlockPos.betweenClosed(from, to).forEach(pos -> helper.setBlock(pos, state));
    }

    private static HalyardWinchBlockEntity placeWinch(GameTestHelper helper) {
        return placeWinch(helper, Direction.DOWN, true);
    }

    private static HalyardWinchBlockEntity placeWinch(GameTestHelper helper, Direction facing, boolean alongFirst) {
        helper.setBlock(WINCH, SailingRegistry.HALYARD_WINCH.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, facing)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, alongFirst));
        return helper.getBlockEntity(WINCH);
    }

    private static HalyardWinchBlockEntity placeSailAndWinch(GameTestHelper helper) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
        return placeWinch(helper);
    }

    /** A positive speed lets the sail out; a negative one takes it in. */
    private static void placeMotor(GameTestHelper helper, int speed) {
        helper.setBlock(MOTOR, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.EAST));
        drive(helper.getLevel(), helper.absolutePos(MOTOR), speed);
    }

    public static void drive(Level level, BlockPos motor, int speed) {
        BlockEntityBehaviour.get(level, motor, ScrollValueBehaviour.TYPE).setValue(speed);
    }

    public static void superGlue(GameTestHelper helper, BlockPos from, BlockPos to) {
        helper.getLevel().addFreshEntity(new SuperGlueEntity(helper.getLevel(),
                SuperGlueEntity.span(helper.absolutePos(from), helper.absolutePos(to))));
    }

    private static void honeyGlue(GameTestHelper helper, BlockPos from, BlockPos to) {
        try {
            Entity glue = (Entity) Class.forName("dev.simulated_team.simulated.content.entities.honey_glue.HoneyGlueEntity")
                    .getConstructor(Level.class, AABB.class).newInstance(helper.getLevel(),
                            SuperGlueEntity.span(helper.absolutePos(from), helper.absolutePos(to)));
            helper.getLevel().addFreshEntity(glue);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** A hull 7 blocks square, with a mast behind the sail that carries the winch and its motor. */
    private static void buildHull(GameTestHelper helper) {
        BlockPos mastFoot = WINCH.offset(0, -6, 1);
        fill(helper, mastFoot.offset(-3, 0, -4), mastFoot.offset(3, 0, 2), Blocks.SPRUCE_PLANKS.defaultBlockState());
        fill(helper, mastFoot.above(), WINCH.south(), Blocks.SPRUCE_LOG.defaultBlockState());
        superGlue(helper, mastFoot.offset(-3, 0, -4), mastFoot.offset(3, 0, 2));
        superGlue(helper, mastFoot, WINCH.south());
        superGlue(helper, MOTOR, WINCH.south());
    }

    /** Where a ship is, and how far its blocks were moved to get there. */
    public record Ship(ServerSubLevel level, BlockPos offset) {
        public BlockPos at(GameTestHelper helper, BlockPos pos) {
            return helper.absolutePos(pos).offset(offset);
        }

        HalyardWinchBlockEntity winch(GameTestHelper helper) {
            return (HalyardWinchBlockEntity) helper.getLevel().getBlockEntity(at(helper, WINCH));
        }

        public Vector3d velocity() {
            return RigidBodyHandle.of(level).getLinearVelocity(new Vector3d());
        }

        /** How far the ship leans from upright, in degrees. */
        public double lean() {
            return Math.toDegrees(level.logicalPose().transformNormal(new Vector3d(0, 1, 0)).angle(new Vector3d(0, 1, 0)));
        }
    }

    /** Does what the Physics Assembler does when its lever is pulled. */
    private static Ship launch(GameTestHelper helper) {
        return launch(helper, WINCH.south());
    }

    public static Ship launch(GameTestHelper helper, BlockPos from) {
        try {
            BlockPos start = helper.absolutePos(from);
            Object result = Class.forName("dev.simulated_team.simulated.util.SimAssemblyHelper")
                    .getMethod("assembleFromSingleBlock", Level.class, BlockPos.class, BlockPos.class, boolean.class, boolean.class)
                    .invoke(null, helper.getLevel(), start, start, true, true);
            return new Ship((ServerSubLevel) result.getClass().getMethod("subLevel").invoke(result),
                    (BlockPos) result.getClass().getMethod("offset").invoke(result));
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    private static void land(GameTestHelper helper, Ship ship, BlockPos goal, Rotation rotation) {
        try {
            Class.forName("dev.simulated_team.simulated.util.SimAssemblyHelper").getMethod("disassembleSubLevel",
                    Level.class, SubLevel.class, BlockPos.class, BlockPos.class, Rotation.class, boolean.class)
                    .invoke(null, helper.getLevel(), ship.level, ship.at(helper, WINCH), helper.absolutePos(goal), rotation, false);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    // Checking

    private static int count(GameTestHelper helper, Block block) {
        int[] count = {0};
        BlockPos.betweenClosed(BlockPos.ZERO, new BlockPos(39, 23, 39)).forEach(pos -> {
            if (helper.getBlockState(pos).is(block)) {
                count[0]++;
            }
        });
        return count[0];
    }

    private static int size(HalyardWinchBlockEntity winch) {
        return winch.sail() == null ? 0 : winch.sail().getBlocks().size();
    }

    public static void require(GameTestHelper helper, boolean condition, String message) {
        if (!condition) {
            helper.fail(message);
        }
    }

    private static void requireEqual(GameTestHelper helper, Object actual, Object expected, String what) {
        require(helper, expected.equals(actual), what + " should be " + expected + " but is " + actual);
    }

    private static void requireNoError(GameTestHelper helper, HalyardWinchBlockEntity winch) {
        if (winch.getLastAssemblyException() != null) {
            helper.fail("Assembly failed: " + winch.getLastAssemblyException().component.getString());
        }
    }

    // Assembling

    @GameTest(template = ARENA)
    public static void setsAndUnpacksByHand(GameTestHelper helper) {
        // A mast the sail only leans on isn't part of it.
        fill(helper, TOP_LEFT.west(), TOP_LEFT.west().below(3), Blocks.SPRUCE_LOG.defaultBlockState());
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.startSequence().thenExecuteAfter(2, () -> helper.useBlock(WINCH, player)).thenExecuteAfter(2, () -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
            requireEqual(helper, winch.sail().cloth().size(), SAIL_SIZE, "Blocks catching wind");
            requireEqual(helper, count(helper, AllBlocks.SAIL.get()), 0, "Sails left in the world");
            requireEqual(helper, count(helper, Blocks.SPRUCE_LOG), 4, "Mast");
            helper.useBlock(WINCH, player);
        }).thenExecuteAfter(2, () -> {
            requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails put back");
            requireEqual(helper, helper.getBlockState(TOP_LEFT), sail(), "Corner");
        }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void rejectsOtherBlocks(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        BlockPos plank = BOTTOM_RIGHT.below();
        helper.setBlock(plank, Blocks.OAK_PLANKS);
        superGlue(helper, BOTTOM_RIGHT, plank);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireError(helper, winch, "Cannot assemble sail, glued blocks contain incompatible blocks (Oak Planks)");
            requireEqual(helper, winch.getLastAssemblyException().getPosition(), helper.absolutePos(plank), "Blamed block");
            requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails left alone");
        }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void namesBlocksInSuperGlue(GameTestHelper helper) {
        namesBlocksInGlue(helper, SailTests::superGlue);
    }

    @GameTest(template = ARENA)
    public static void namesBlocksInHoneyGlue(GameTestHelper helper) {
        namesBlocksInGlue(helper, SailTests::honeyGlue);
    }

    /** Each kind of block is named once, and only the first three kinds. */
    private static void namesBlocksInGlue(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        List<Block> bad = List.of(Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.OAK_PLANKS, Blocks.STONE, Blocks.DIRT);
        for (int i = 0; i < bad.size(); i++) {
            helper.setBlock(BOTTOM_RIGHT.offset(-i, -1, 0), bad.get(i));
        }
        glue.accept(helper, TOP_LEFT, BOTTOM_RIGHT.below());
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            String error = error(winch);
            List<String> names = List.of(error.substring(error.indexOf('(') + 1, error.length() - 1).split(", "));
            require(helper, names.size() == 3 && names.containsAll(List.of("Oak Planks", "Stone", "Dirt")), "Named " + error);
            helper.setBlock(BOTTOM_RIGHT.below(), Blocks.GLASS);
            winch.assemble();
            String longer = error(winch);
            require(helper, longer.endsWith("...)") && longer.split(", ").length == 4, "Four kinds named as " + longer);
        }).thenSucceed();
    }

    private static String error(HalyardWinchBlockEntity winch) {
        AssemblyException error = winch.getLastAssemblyException();
        return error == null ? "no error" : error.component.getString();
    }

    private static void requireError(GameTestHelper helper, HalyardWinchBlockEntity winch, String expected) {
        requireEqual(helper, error(winch), expected, "Error");
    }

    /** A winch that can't take a sail flashes red once, as an overstressed block does, each time it is tried. */
    @GameTest(template = ARENA)
    public static void flashesWhenItFails(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeWinch(helper);
        HolderLookup.Provider registries = helper.getLevel().registryAccess();
        HalyardWinchBlockEntity client = new HalyardWinchBlockEntity(winch.getBlockPos(), winch.getBlockState());
        helper.startSequence().thenExecuteAfter(2, () -> {
            for (int attempt = 0; attempt < 2; attempt++) {
                winch.assemble();
                client.readClient(winch.getUpdateTag(registries), registries);
                requireEqual(helper, flash(client), 1f, "Flash");
                requireError(helper, client, "The winch isn't touching a sail");
                setFlash(client, 0);
                client.readClient(winch.getUpdateTag(registries), registries);
                requireEqual(helper, flash(client), 0f, "Flash after a later update");
            }
        }).thenSucceed();
    }

    private static KineticEffectHandlerAccessor effects(HalyardWinchBlockEntity winch) {
        return (KineticEffectHandlerAccessor) ObfuscationReflectionHelper.getPrivateValue(KineticBlockEntity.class, winch, "effects");
    }

    private static float flash(HalyardWinchBlockEntity winch) {
        return effects(winch).sableSailing$overStressedEffect();
    }

    private static void setFlash(HalyardWinchBlockEntity winch, float effect) {
        effects(winch).sableSailing$setOverStressedEffect(effect);
    }

    @GameTest(template = ARENA)
    public static void rejectsBareWinch(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() ->
                require(helper, winch.getLastAssemblyException() != null, "A winch with no sail gave no error")).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void takesAccessories(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.setBlock(BOTTOM_RIGHT.below(), Blocks.CHAIN);
        superGlue(helper, BOTTOM_RIGHT, BOTTOM_RIGHT.below());
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), SAIL_SIZE + 1, "Sail size");
            requireEqual(helper, winch.sail().cloth().size(), SAIL_SIZE, "Blocks catching wind");
        }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void joinsWoolWithSuperGlue(GameTestHelper helper) {
        joinsWoolWithGlue(helper, SailTests::superGlue, AllEntityTypes.SUPER_GLUE.get());
    }

    @GameTest(template = ARENA)
    public static void joinsWoolWithHoneyGlue(GameTestHelper helper) {
        joinsWoolWithGlue(helper, SailTests::honeyGlue, honeyGlueType());
    }

    private static void joinsWoolWithGlue(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue,
            EntityType<?> type) {
        placeWoolSail(helper, glue);
        HalyardWinchBlockEntity winch = placeWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
            requireEqual(helper, helper.getEntities(type).size(), 0, "Glue left by a set sail");
            winch.unpackSail();
            requireEqual(helper, helper.getEntities(type).size(), 1, "Glue put back");
        }).thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), SAIL_SIZE, "Sail size the second time");
        }).thenSucceed();
    }

    private static EntityType<?> honeyGlueType() {
        return BuiltInRegistries.ENTITY_TYPE.get(ResourceLocation.parse("simulated:honey_glue"));
    }

    private static void placeWoolSail(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, Blocks.RED_WOOL.defaultBlockState());
        glue.accept(helper, TOP_LEFT, BOTTOM_RIGHT);
    }

    /** In a box around the whole ship, there is no telling the sail from any wool in the hull. */
    @GameTest(template = ARENA)
    public static void refusesSailInHoneyGlueWithWinch(GameTestHelper helper) {
        refusesSailInGlueWithWinch(helper, SailTests::honeyGlue);
    }

    @GameTest(template = ARENA)
    public static void refusesSailInSuperGlueWithWinch(GameTestHelper helper) {
        refusesSailInGlueWithWinch(helper, SailTests::superGlue);
    }

    private static void refusesSailInGlueWithWinch(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue) {
        placePatchwork(helper);
        glue.accept(helper, WINCH.below(3), WINCH.offset(4, 0, 1));
        HalyardWinchBlockEntity winch = placeWinch(helper, Direction.EAST, false);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireGluedToWinch(helper, winch);
            requireEqual(helper, count(helper, Blocks.WHITE_WOOL), 13, "Wool left in the world");
        }).thenSucceed();
    }

    /** The same goes for Create's sails, even though they need no glue, and for a box with only some of them in it. */
    @GameTest(template = ARENA)
    public static void refusesSailPartlyInHoneyGlueWithWinch(GameTestHelper helper) {
        refusesSailPartlyInGlueWithWinch(helper, SailTests::honeyGlue);
    }

    @GameTest(template = ARENA)
    public static void refusesSailPartlyInSuperGlueWithWinch(GameTestHelper helper) {
        refusesSailPartlyInGlueWithWinch(helper, SailTests::superGlue);
    }

    private static void refusesSailPartlyInGlueWithWinch(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        glue.accept(helper, WINCH, WINCH.below());
        helper.startSequence().thenExecuteAfter(2, winch::assemble)
                .thenExecute(() -> requireGluedToWinch(helper, winch)).thenSucceed();
    }

    private static void requireGluedToWinch(GameTestHelper helper, HalyardWinchBlockEntity winch) {
        AssemblyException error = winch.getLastAssemblyException();
        require(helper, error != null && error.component.getContents() instanceof TranslatableContents text
                && text.getKey().equals("sable_sailing.assembly.glued_to_winch"), "Took the sail, or for another reason: "
                + (error == null ? "no error" : error.component.getString()));
    }

    /** Only the winch's own box matters, not whether the ship is held together with honey glue. */
    @GameTest(template = ARENA)
    public static void takesSailOutsideShipsHoneyGlue(GameTestHelper helper) {
        placePatchwork(helper);
        honeyGlue(helper, WINCH.below(3), WINCH);
        honeyGlue(helper, WINCH.offset(1, -2, 0), WINCH.offset(4, 0, 1));
        workPatchwork(helper, placeWinch(helper, Direction.EAST, false));
    }

    /** A ragged sail east of a mast, two blocks deep. */
    private static void placePatchwork(GameTestHelper helper) {
        BlockPos corner = WINCH.offset(1, -2, 0);
        for (BlockPos wool : List.of(new BlockPos(0, 0, 0), new BlockPos(1, 0, 0), new BlockPos(3, 0, 0),
                new BlockPos(1, 0, 1), new BlockPos(2, 0, 1), new BlockPos(2, 1, 0), new BlockPos(3, 1, 0),
                new BlockPos(0, 1, 1), new BlockPos(1, 1, 1), new BlockPos(2, 1, 1),
                new BlockPos(0, 2, 0), new BlockPos(1, 2, 0), new BlockPos(2, 2, 0))) {
            helper.setBlock(corner.offset(wool), Blocks.WHITE_WOOL);
        }
        fill(helper, WINCH.below(3), WINCH.below(), Blocks.SPRUCE_LOG.defaultBlockState());
    }

    private static void gluePatchwork(GameTestHelper helper) {
        superGlue(helper, WINCH.offset(1, -2, 0), WINCH.offset(4, 0, 1));
    }

    /** Takes a patchwork sail in and out again, and checks that all of it is there. */
    private static void workPatchwork(GameTestHelper helper, HalyardWinchBlockEntity winch) {
        BlockPos motor = WINCH.north();
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), 13, "Sail size");
            requireEqual(helper, count(helper, Blocks.SPRUCE_LOG), 3, "Mast");
            helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(CreativeMotorBlock.FACING, Direction.SOUTH));
            drive(helper.getLevel(), helper.absolutePos(motor), -FAST);
        }).thenExecuteAfter(15, () -> {
            require(helper, winch.isFurled(), "Not furled");
            requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 3, "Rolls");
            for (int down = 0; down < 3; down++) {
                BlockState roll = helper.getBlockState(WINCH.east().below(down));
                require(helper, roll.is(SailingRegistry.FURLED_SAIL) && roll.getValue(FurledSailBlock.ALONG) == Direction.UP
                        && roll.getValue(FurledSailBlock.THICK), "No thick upright roll " + down + " below the winch, but " + roll);
            }
            requireEqual(helper, count(helper, Blocks.WHITE_WOOL), 0, "Wool left in the world");
            drive(helper.getLevel(), helper.absolutePos(motor), FAST);
        }).thenExecuteAfter(15, () -> {
            requireEqual(helper, size(winch), 13, "Sail size after unfurling");
            winch.unpackSail();
            requireEqual(helper, count(helper, Blocks.WHITE_WOOL), 13, "Wool put back");
        }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void takesSailInFront(GameTestHelper helper) {
        placePatchwork(helper);
        gluePatchwork(helper);
        workPatchwork(helper, placeWinch(helper, Direction.EAST, false));
    }

    /** As in any of Create's contraptions, boxes of glue that only touch don't join what is in them. */
    @GameTest(template = ARENA)
    public static void touchingSuperGlueStaysApart(GameTestHelper helper) {
        touchingGlueStaysApart(helper, SailTests::superGlue);
    }

    @GameTest(template = ARENA)
    public static void touchingHoneyGlueStaysApart(GameTestHelper helper) {
        touchingGlueStaysApart(helper, SailTests::honeyGlue);
    }

    private static void touchingGlueStaysApart(GameTestHelper helper, TriConsumer<GameTestHelper, BlockPos, BlockPos> glue) {
        placePatchwork(helper);
        glue.accept(helper, WINCH.east(), WINCH.east(3));
        glue.accept(helper, WINCH.offset(1, -2, 0), WINCH.offset(4, -1, 1));
        HalyardWinchBlockEntity winch = placeWinch(helper, Direction.EAST, false);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), 3, "Sail size");
        }).thenSucceed();
    }

    /** A box of honey glue holds all that is in it, even wool that touches the rest only along an edge or not at all. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void honeyGlueJoinsAcrossGaps(GameTestHelper helper) {
        BlockPos corner = WINCH.offset(1, -2, 0);
        List<BlockPos> wool = List.of(new BlockPos(0, 2, 0), new BlockPos(1, 2, 0), new BlockPos(2, 2, 0),
                new BlockPos(3, 1, 0), new BlockPos(0, 1, 1), new BlockPos(1, 1, 1), new BlockPos(2, 1, 1),
                new BlockPos(0, 0, 0), new BlockPos(3, 0, 0), new BlockPos(1, 0, 1), new BlockPos(2, 0, 1));
        wool.forEach(pos -> helper.setBlock(corner.offset(pos), Blocks.WHITE_WOOL));
        fill(helper, WINCH.below(3), WINCH.below(), Blocks.SPRUCE_LOG.defaultBlockState());
        honeyGlue(helper, corner, corner.offset(3, 2, 0));
        honeyGlue(helper, corner.offset(0, 0, 1), corner.offset(2, 1, 1));
        honeyGlue(helper, corner, corner.offset(0, 1, 1));
        HalyardWinchBlockEntity winch = placeWinch(helper, Direction.EAST, false);
        BlockPos motor = WINCH.north();
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            requireEqual(helper, size(winch), wool.size(), "Sail size");
            requireEqual(helper, count(helper, Blocks.SPRUCE_LOG), 3, "Mast");
            requireEqual(helper, helper.getEntities(honeyGlueType()).size(), 0, "Glue left by a set sail");
            helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState()
                    .setValue(CreativeMotorBlock.FACING, Direction.SOUTH));
            drive(helper.getLevel(), helper.absolutePos(motor), -FAST);
        }).thenExecuteAfter(15, () -> {
            require(helper, winch.isFurled(), "Not furled");
            requireEqual(helper, count(helper, Blocks.WHITE_WOOL), 0, "Wool left in the world");
            drive(helper.getLevel(), helper.absolutePos(motor), FAST);
        }).thenExecuteAfter(15, () -> {
            winch.unpackSail();
            wool.forEach(pos -> helper.assertBlockPresent(Blocks.WHITE_WOOL, corner.offset(pos)));
            requireEqual(helper, helper.getEntities(honeyGlueType()).size(), 3, "Glue put back");
        }).thenSucceed();
    }

    /** What is in the sail's box is stuck to it, so a plank there is refused even if nothing joins it to the cloth. */
    @GameTest(template = ARENA)
    public static void rejectsOtherBlocksAcrossGapInHoneyGlue(GameTestHelper helper) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
        BlockPos plank = BOTTOM_RIGHT.below(2);
        helper.setBlock(plank, Blocks.OAK_PLANKS);
        honeyGlue(helper, TOP_LEFT, plank);
        HalyardWinchBlockEntity winch = placeWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireError(helper, winch, "Cannot assemble sail, glued blocks contain incompatible blocks (Oak Planks)");
            requireEqual(helper, winch.getLastAssemblyException().getPosition(), helper.absolutePos(plank), "Blamed block");
            requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails left alone");
        }).thenSucceed();
    }

    /** The winch stands on the mast, with the sail at its side. */
    @GameTest(template = ARENA)
    public static void takesSailAtItsSide(GameTestHelper helper) {
        placePatchwork(helper);
        gluePatchwork(helper);
        workPatchwork(helper, placeWinch(helper, Direction.UP, false));
    }

    @GameTest(template = ARENA)
    public static void ignoresSailAtShaftAndBack(GameTestHelper helper) {
        // Facing away from the sail, and then with one end of the shaft towards it.
        placePatchwork(helper);
        helper.startSequence().thenExecute(() -> placeWinch(helper, Direction.WEST, false).assemble()).thenExecute(() -> {
            HalyardWinchBlockEntity winch = helper.getBlockEntity(WINCH);
            require(helper, winch.getLastAssemblyException() != null, "Took a sail at its back");
            helper.setBlock(WINCH, Blocks.AIR);
            placeWinch(helper, Direction.UP, true).assemble();
        }).thenExecute(() -> {
            HalyardWinchBlockEntity winch = helper.getBlockEntity(WINCH);
            require(helper, winch.getLastAssemblyException() != null, "Took a sail at the end of its shaft");
        }).thenSucceed();
    }

    // Furling

    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void furlsAndUnfurls(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -16))
                // 16 RPM is 4.8 degrees a tick, so the default 360 degrees take 75 ticks.
                .thenExecuteAfter(40, () -> {
                    require(helper, winch.isSet(), "Furled too soon");
                    require(helper, Math.abs(winch.openness(1) - 0.5) < 0.1, "Half-way in, openness is " + winch.openness(1));
                }).thenExecuteAfter(45, () -> {
                    require(helper, winch.isFurled(), "Not furled; openness is " + winch.openness(1));
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls");
                    for (BlockPos pos : BlockPos.betweenClosed(TOP_LEFT, TOP_LEFT.east(4))) {
                        helper.assertBlockPresent(SailingRegistry.FURLED_SAIL.get(), pos);
                        requireEqual(helper, helper.getBlockState(pos).getValue(FurledSailBlock.FACING), Direction.UP, "Roll facing");
                    }
                    helper.assertEntityNotPresent(SailingRegistry.SAIL_ENTITY.get());
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, () -> {
                    requireEqual(helper, winch.openness(1), 1f, "Openness");
                    requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 0, "Rolls left");
                    winch.unpackSail();
                }).thenExecute(() -> {
                    requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails put back");
                    requireEqual(helper, helper.getBlockState(BOTTOM_RIGHT), sail(), "Corner");
                }).thenSucceed();
    }

    /** Power through the base works the same way round as through the shaft, and stops once the base is turned away from it. */
    @GameTest(template = ARENA)
    public static void turnsThroughItsBase(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        BlockPos motor = WINCH.above();
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.DOWN));
            // A motor that faces down turns the other way from one that faces up.
            drive(helper.getLevel(), helper.absolutePos(motor), FAST);
        }).thenExecuteAfter(15, () -> {
            requireEqual(helper, winch.getSpeed(), (float) -FAST, "Speed");
            require(helper, winch.isFurled(), "Not furled; openness is " + winch.openness(1));
            drive(helper.getLevel(), helper.absolutePos(motor), -FAST);
        }).thenExecuteAfter(15, () -> {
            requireEqual(helper, winch.openness(1), 1f, "Openness");
            BlockPos pos = winch.getBlockPos();
            HalyardWinchBlock block = SailingRegistry.HALYARD_WINCH.get();
            block.onWrenched(winch.getBlockState(), new UseOnContext(helper.getLevel(), player, InteractionHand.MAIN_HAND,
                    ItemStack.EMPTY, new BlockHitResult(pos.getCenter(), Direction.EAST, pos, false)));
            require(helper, winch.getBlockState().getValue(BlockStateProperties.FACING).getAxis() == Direction.Axis.Z,
                    "The wrench left it as " + winch.getBlockState());
            requireEqual(helper, block.getRotationAxis(winch.getBlockState()), Direction.Axis.X, "Shaft");
        }).thenExecuteAfter(3, () -> requireEqual(helper, winch.getSpeed(), 0f, "Speed with its base turned away")).thenSucceed();
    }

    /** Wool makes a thick roll above it; the plain sails beside it still make thin ones. */
    @GameTest(template = ARENA, timeoutTicks = 200)
    public static void woolMakesThickRolls(GameTestHelper helper) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
        BlockPos wool = TOP_LEFT.below(2);
        helper.setBlock(wool, Blocks.RED_WOOL);
        superGlue(helper, wool, wool.east());
        HalyardWinchBlockEntity winch = placeWinch(helper);
        winch.assemble();
        requireNoError(helper, winch);
        placeMotor(helper, -FAST);
        helper.startSequence()
                .thenWaitUntil(() -> require(helper, winch.isFurled(), "The sail isn't furled"))
                .thenExecute(() -> {
                    for (int x = 0; x < 5; x++) {
                        requireEqual(helper, helper.getBlockState(TOP_LEFT.east(x)).getValue(FurledSailBlock.THICK), x == 0,
                                "Thickness of roll " + x);
                    }
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                })
                .thenWaitUntil(() -> require(helper, winch.isSet() && winch.openness(1) == 1, "The sail isn't set"))
                .thenExecute(winch::unpackSail)
                .thenExecute(() -> helper.assertBlockPresent(Blocks.RED_WOOL, wool))
                .thenSucceed();
    }

    /** Super glue goes into the roll and comes back out with the sail. */
    @GameTest(template = ARENA)
    public static void furlingKeepsSuperGlue(GameTestHelper helper) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, Blocks.RED_WOOL.defaultBlockState());
        superGlue(helper, TOP_LEFT, BOTTOM_RIGHT);
        HalyardWinchBlockEntity winch = placeWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    helper.assertEntityNotPresent(AllEntityTypes.SUPER_GLUE.get());
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, winch::unpackSail).thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
                    requireNoError(helper, winch);
                    requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
                }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void brokenRollDropsItsSails(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    helper.getLevel().destroyBlock(helper.absolutePos(TOP_LEFT), true);
                    int dropped = helper.getEntities(EntityType.ITEM).stream().map(ItemEntity::getItem)
                            .filter(stack -> stack.is(AllBlocks.SAIL.asItem())).mapToInt(ItemStack::getCount).sum();
                    requireEqual(helper, dropped, 4, "Sails dropped");
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, () -> requireEqual(helper, size(winch), SAIL_SIZE - 4, "Sail size")).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void brokenWinchLeavesSail(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble)
                .thenExecuteAfter(2, () -> helper.destroyBlock(WINCH))
                .thenExecuteAfter(2, () -> requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails put back"))
                .thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void newWinchTakesOverFurledSail(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    helper.destroyBlock(MOTOR);
                    helper.destroyBlock(WINCH);
                }).thenExecuteAfter(2, () -> {
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls left hanging");
                    placeWinch(helper).assemble();
                    placeMotor(helper, FAST);
                }).thenExecuteAfter(15, () -> requireEqual(helper, size(helper.getBlockEntity(WINCH)), SAIL_SIZE, "Sail size"))
                .thenSucceed();
    }

    /** The slider's box covers the middle of the winch, so a click there has to work like one beside it. */
    @GameTest(template = ARENA)
    public static void clickOnSliderAssembles(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, () -> winch.getBehaviour(ScrollValueBehaviour.TYPE).onShortInteract(
                helper.makeMockPlayer(GameType.SURVIVAL), InteractionHand.MAIN_HAND, Direction.NORTH, null))
                .thenExecute(() -> requireEqual(helper, size(winch), SAIL_SIZE, "Sail size")).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void jamsWithoutRoom(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            fill(helper, TOP_LEFT, TOP_LEFT.east(4), Blocks.STONE.defaultBlockState());
            placeMotor(helper, -FAST);
        }).thenExecuteAfter(15, () -> {
            require(helper, winch.isSet(), "Furled into stone");
            require(helper, winch.getLastAssemblyException() != null, "No error shown");
            requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
        }).thenSucceed();
    }

    /** The roll carries on across a gap in the sail's edge, as the sail below has to go somewhere. */
    @GameTest(template = ARENA)
    public static void rollsAcrossGapInEdge(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.setBlock(TOP_LEFT.east(3), Blocks.AIR);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls");
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, () -> requireEqual(helper, size(winch), SAIL_SIZE - 1, "Sail size")).thenSucceed();
    }

    /** A broken roll takes its stretch of sail with it, and one beyond it would be left hanging in mid-air. */
    @GameTest(template = ARENA)
    public static void brokenRollLeavesNoneFloating(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    helper.destroyBlock(TOP_LEFT.east(3));
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, () -> {
                    requireEqual(helper, size(winch), SAIL_SIZE - 4, "Sail size");
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), -FAST);
                }).thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled again");
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 3, "Rolls");
                }).thenSucceed();
    }

    /** A wide sail's far rolls may be in chunks that aren't loaded. Here the winch is told that its sail is enormous. */
    @GameTest(template = ARENA)
    public static void waitsForUnloadedRolls(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    setReach(winch, 2000);
                    drive(helper.getLevel(), helper.absolutePos(MOTOR), FAST);
                }).thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Let out a sail that isn't all loaded");
                    setReach(winch, 2);
                }).thenExecuteAfter(15, () -> requireEqual(helper, size(winch), SAIL_SIZE, "Sail size")).thenSucceed();
    }

    private static void setReach(HalyardWinchBlockEntity winch, int reach) {
        try {
            Field field = HalyardWinchBlockEntity.class.getDeclaredField("rollReach");
            field.setAccessible(true);
            field.setInt(winch, reach);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    @GameTest(template = ARENA)
    public static void winchRecoversFromKilledSail(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.startSequence().thenExecuteAfter(2, winch::assemble)
                .thenExecuteAfter(2, () -> helper.getEntities(SailingRegistry.SAIL_ENTITY.get()).getFirst().kill())
                .thenExecuteAfter(2, () -> {
                    require(helper, !winch.isSet(), "The winch still has its sail");
                    fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
                    helper.useBlock(WINCH, player);
                    requireEqual(helper, size(winch), SAIL_SIZE, "Size of the new sail");
                }).thenSucceed();
    }

    /** A set sail finds its winch again after both are saved and loaded. */
    @GameTest(template = ARENA)
    public static void survivesReload(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        honeyGlue(helper, TOP_LEFT, BOTTOM_RIGHT);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecuteAfter(2, () -> {
            SailContraptionEntity old = helper.getEntities(SailingRegistry.SAIL_ENTITY.get()).getFirst();
            CompoundTag saved = new CompoundTag();
            old.save(saved);
            CompoundTag savedWinch = winch.saveWithFullMetadata(helper.getLevel().registryAccess());
            old.discard();
            BlockPos pos = helper.absolutePos(WINCH);
            helper.getLevel().removeBlockEntity(pos);
            helper.getLevel().setBlockEntity(BlockEntity.loadStatic(pos,
                    helper.getBlockState(WINCH), savedWinch, helper.getLevel().registryAccess()));
            saved.remove("UUID");
            helper.getLevel().addFreshEntity(EntityType.create(saved, helper.getLevel()).orElseThrow());
        }).thenExecuteAfter(5, () -> {
            HalyardWinchBlockEntity loaded = helper.getBlockEntity(WINCH);
            require(helper, loaded != winch, "The winch wasn't replaced");
            require(helper, loaded.isSet(), "The sail isn't set");
            requireEqual(helper, size(loaded), SAIL_SIZE, "Sail size");
            loaded.unpackSail();
            requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails put back");
            requireEqual(helper, helper.getEntities(honeyGlueType()).size(), 1, "Glue put back");
        }).thenSucceed();
    }

    // On ships

    /** The Physics Assembler lays a set sail down as blocks, and it can be set again on the ship. */
    @GameTest(template = ARENA)
    public static void setSailJoinsShip(GameTestHelper helper) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
        setSailJoinsShip(helper, AllBlocks.SAIL.get());
    }

    /** Only the winch holds on to this one, as its glue doesn't reach the ship. */
    @GameTest(template = ARENA)
    public static void setWoolSailJoinsShip(GameTestHelper helper) {
        placeWoolSail(helper, SailTests::superGlue);
        setSailJoinsShip(helper, Blocks.RED_WOOL);
    }

    @GameTest(template = ARENA)
    public static void setWoolSailInHoneyGlueJoinsShip(GameTestHelper helper) {
        placeWoolSail(helper, SailTests::honeyGlue);
        setSailJoinsShip(helper, Blocks.RED_WOOL);
    }

    /** Out to a ship and back with honey glue, which Create and Simulated leave the winch to see to. */
    @GameTest(template = ARENA)
    public static void honeyGlueTravelsWithSetSail(GameTestHelper helper) {
        honeyGlueTravelsWithSail(helper, false);
    }

    @GameTest(template = ARENA)
    public static void honeyGlueTravelsWithFurledSail(GameTestHelper helper) {
        honeyGlueTravelsWithSail(helper, true);
    }

    private static void honeyGlueTravelsWithSail(GameTestHelper helper, boolean furled) {
        placeWoolSail(helper, SailTests::honeyGlue);
        HalyardWinchBlockEntity winch = placeWinch(helper);
        buildHull(helper);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, furled ? -FAST : 0))
                .thenExecuteAfter(15, () -> {
                    requireEqual(helper, winch.isFurled(), furled, "Furled");
                    ship[0] = launch(helper);
                    requireEqual(helper, helper.getEntities(honeyGlueType()).size(), 0, "Glue left behind");
                }).thenExecuteAfter(3, () -> {
                    if (!furled) {
                        ship[0].winch(helper).assemble();
                        requireEqual(helper, size(ship[0].winch(helper)), SAIL_SIZE, "Sail size aboard");
                    }
                    land(helper, ship[0], WINCH, Rotation.CLOCKWISE_90);
                }).thenExecuteAfter(3, () -> drive(helper.getLevel(), helper.absolutePos(WINCH.north()), furled ? FAST : 0))
                .thenExecuteAfter(15, () -> {
                    HalyardWinchBlockEntity landed = helper.getBlockEntity(WINCH);
                    landed.unpackSail();
                    requireEqual(helper, count(helper, Blocks.RED_WOOL), SAIL_SIZE, "Wool landed");
                    requireEqual(helper, helper.getEntities(honeyGlueType()).size(), 1, "Glue landed");
                    landed.assemble();
                    requireNoError(helper, landed);
                    requireEqual(helper, size(landed), SAIL_SIZE, "Sail size after landing");
                }).thenSucceed();
    }

    private static void setSailJoinsShip(GameTestHelper helper, Block cloth) {
        HalyardWinchBlockEntity winch = placeWinch(helper);
        buildHull(helper);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecuteAfter(2, () -> {
            requireNoError(helper, winch);
            ship[0] = launch(helper);
            requireEqual(helper, count(helper, cloth), 0, "Sails left behind");
        }).thenExecuteAfter(2, () -> {
            HalyardWinchBlockEntity aboard = ship[0].winch(helper);
            require(helper, aboard != null && !aboard.isSet() && !aboard.isFurled(), "The winch should have let go of its sail");
            aboard.assemble();
            requireNoError(helper, aboard);
            requireEqual(helper, size(aboard), SAIL_SIZE, "Sail size aboard");
        }).thenSucceed();
    }

    /** A furled sail travels rolled up, and comes out right even when the ship lands facing another way. */
    @GameTest(template = ARENA)
    public static void furledSailTravelsAndTurns(GameTestHelper helper) {
        furlTravelAndTurn(helper, Direction.DOWN);
    }

    /** The winch is mounted flat on the mast, so the sail hangs from its side. */
    @GameTest(template = ARENA)
    public static void furledSailAtSideTravelsAndTurns(GameTestHelper helper) {
        furlTravelAndTurn(helper, Direction.NORTH);
    }

    private static void furlTravelAndTurn(GameTestHelper helper, Direction winchFacing) {
        fill(helper, TOP_LEFT, BOTTOM_RIGHT, sail());
        HalyardWinchBlockEntity winch = placeWinch(helper, winchFacing, true);
        buildHull(helper);
        Ship[] ship = new Ship[1];
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    ship[0] = launch(helper);
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 0, "Rolls left behind");
                    require(helper, helper.getEntities(EntityType.ITEM).isEmpty(), "The sail dropped as items");
                }).thenExecuteAfter(3, () -> {
                    require(helper, ship[0].winch(helper).isFurled(), "The winch forgot its sail");
                    land(helper, ship[0], WINCH, Rotation.CLOCKWISE_90);
                }).thenExecuteAfter(3, () -> {
                    HalyardWinchBlockEntity landed = helper.getBlockEntity(WINCH);
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls landed");
                    require(helper, landed.isFurled(), "The landed winch forgot its sail");
                    drive(helper.getLevel(), helper.absolutePos(WINCH.north()), FAST);
                }).thenExecuteAfter(15, () -> {
                    HalyardWinchBlockEntity landed = helper.getBlockEntity(WINCH);
                    requireEqual(helper, size(landed), SAIL_SIZE, "Sail size after landing");
                    landed.unpackSail();
                    BlockState turned = sail().setValue(SailBlock.FACING, Direction.EAST);
                    for (BlockPos pos : BlockPos.betweenClosed(WINCH.offset(0, -4, -2), WINCH.offset(0, -1, 2))) {
                        requireEqual(helper, helper.getBlockState(pos), turned, "Sail at " + pos);
                    }
                }).thenSucceed();
    }

    /** Glue that holds parts of the ship together may reach over a gap to the sail too, and has to outlast it. */
    @GameTest(template = ARENA)
    public static void furlingKeepsShipsGlue(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        BlockPos spar = WINCH.above();
        BlockPos end = spar.west(2);
        fill(helper, spar, spar.south(3), Blocks.SPRUCE_LOG.defaultBlockState());
        fill(helper, end, spar, Blocks.SPRUCE_LOG.defaultBlockState());
        helper.setBlock(end.above(), Blocks.SPRUCE_PLANKS);
        superGlue(helper, spar, spar.south(3));
        superGlue(helper, end, spar);
        superGlue(helper, spar, WINCH);
        superGlue(helper, TOP_LEFT, end.above());
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            placeMotor(helper, -FAST);
        }).thenExecuteAfter(15, () -> {
            require(helper, winch.isFurled(), "Not furled");
            Ship ship = launch(helper, spar.south(3));
            requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 0, "Rolls left behind");
            require(helper, ship.winch(helper) != null && ship.winch(helper).isFurled(), "The winch was left behind");
            requireEqual(helper, count(helper, Blocks.SPRUCE_PLANKS), 0, "Planks left behind");
        }).thenSucceed();
    }

    /** A sail two blocks deep still makes a single row of rolls. */
    @GameTest(template = ARENA)
    public static void deepSailRollsUpAndJoinsShip(GameTestHelper helper) {
        fill(helper, TOP_LEFT.north(), BOTTOM_RIGHT, Blocks.RED_WOOL.defaultBlockState());
        superGlue(helper, TOP_LEFT.north(), BOTTOM_RIGHT);
        HalyardWinchBlockEntity winch = placeWinch(helper);
        buildHull(helper);
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> {
            requireNoError(helper, winch);
            placeMotor(helper, -FAST);
        }).thenExecuteAfter(15, () -> {
            requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls");
            launch(helper);
            requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 0, "Rolls left behind");
        }).thenSucceed();
    }

    /** Clears away the ships of earlier tests, which lie where this one's is about to be. */
    public static void clearShips(GameTestHelper helper) {
        SubLevelContainer ships = SubLevelContainer.getContainer(helper.getLevel());
        for (SubLevel wreck : List.copyOf(ships.getAllSubLevels())) {
            ships.removeSubLevel(wreck, SubLevelRemovalReason.REMOVED);
        }
    }

    /** Starts a wind for a test that has the sea to itself. */
    public static void blow(GameTestHelper helper, float heading) {
        clearShips(helper);
        Wind.of(helper.getLevel().getServer()).hold(helper.getLevel().getServer(), heading, 10);
    }

    /** Launches a ship with its sail set and reports its speed after half a second of falling. */
    private static void sail(GameTestHelper helper, float heading, Consumer<Vector3d> check) {
        launchAndSail(helper, placeSailAndWinch(helper), heading, check);
    }

    private static void launchAndSail(GameTestHelper helper, HalyardWinchBlockEntity ashore, float heading,
            Consumer<Vector3d> check) {
        buildHull(helper);
        Ship[] ship = new Ship[1];
        blow(helper, heading);
        // Set before launch, as a sail that is only glued to itself would be left behind.
        helper.startSequence().thenExecuteAfter(2, ashore::assemble)
                .thenExecuteAfter(2, () -> ship[0] = launch(helper))
                .thenExecuteAfter(1, () -> ship[0].winch(helper).assemble())
                .thenExecuteAfter(10, () -> {
                    Vector3d velocity = ship[0].velocity();
                    SableSailing.LOGGER.info("Wind towards {}: ship of mass {} moves at {}, leaning {} degrees", heading,
                            ship[0].level.getMassTracker().getMass(), velocity, ship[0].lean());
                    require(helper, ship[0].level.getPlot().getContraptions().size() == 1, "The sail isn't part of the ship");
                    require(helper, velocity.y < -4, "The ship should be falling, but moves at " + velocity);
                    check.accept(velocity);
                }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "wind_south")
    public static void windAsternPushes(GameTestHelper helper) {
        sail(helper, 0, velocity -> require(helper, velocity.z > 0.1 && Math.abs(velocity.x) < velocity.z / 10,
                "Should be pushed south, but moves at " + velocity));
    }

    @GameTest(template = ARENA, batch = "wind_north")
    public static void windPushesEitherSide(GameTestHelper helper) {
        sail(helper, 180, velocity -> require(helper, velocity.z < -0.1 && Math.abs(velocity.x) < -velocity.z / 10,
                "Should be pushed north, but moves at " + velocity));
    }

    @GameTest(template = ARENA, batch = "wind_west")
    public static void windEdgeOnDoesNot(GameTestHelper helper) {
        sail(helper, 90, velocity -> require(helper, Math.abs(velocity.x) < 0.05 && Math.abs(velocity.z) < 0.05,
                "Should only fall, but moves at " + velocity));
    }

    /** Wool is thick, but it is only the edge of the sail that faces the wind. */
    @GameTest(template = ARENA, batch = "wind_wool_edge")
    public static void windEdgeOnDoesNotPushWool(GameTestHelper helper) {
        placeWoolSail(helper, SailTests::superGlue);
        launchAndSail(helper, placeWinch(helper), 90, velocity -> require(helper, Math.abs(velocity.x) < 0.05 && Math.abs(velocity.z) < 0.05,
                "Should only fall, but moves at " + velocity));
    }

    @GameTest(template = ARENA, batch = "wind_wool")
    public static void windPushesWool(GameTestHelper helper) {
        placeWoolSail(helper, SailTests::superGlue);
        launchAndSail(helper, placeWinch(helper), 0, velocity -> require(helper, velocity.z > 0.1 && Math.abs(velocity.x) < velocity.z / 10,
                "Should be pushed south, but moves at " + velocity));
    }

    /** Seven seconds under sail on the water, with a raft wide enough to carry its sail. */
    @GameTest(template = ARENA, batch = "afloat", timeoutTicks = 500)
    public static void sailsDownwindAfloat(GameTestHelper helper) {
        fill(helper, new BlockPos(0, 0, 0), new BlockPos(39, 10, 39), Blocks.GLASS.defaultBlockState());
        fill(helper, new BlockPos(1, 1, 1), new BlockPos(38, 8, 38), Blocks.WATER.defaultBlockState());
        fill(helper, new BlockPos(1, 9, 1), new BlockPos(38, 10, 38), Blocks.AIR.defaultBlockState());
        placeSailAndWinch(helper);
        buildHull(helper);
        BlockPos low = WINCH.offset(-4, -7, -5);
        BlockPos high = WINCH.offset(4, -7, 5);
        fill(helper, low, high, Blocks.SPRUCE_LOG.defaultBlockState());
        superGlue(helper, low, high);
        superGlue(helper, WINCH.offset(0, -7, 1), WINCH.offset(0, -6, 1));
        blow(helper, 0);
        Ship[] ship = new Ship[1];
        double[] start = new double[1];
        helper.startSequence().thenExecuteAfter(2, () -> ship[0] = launch(helper))
                .thenExecuteAfter(40, () -> {
                    ship[0].winch(helper).assemble();
                    start[0] = ship[0].level.logicalPose().position().z();
                })
                .thenExecuteFor(140, () -> require(helper, ship[0].lean() < 45, "The ship is capsizing"))
                .thenExecute(() -> {
                    double sailed = ship[0].level.logicalPose().position().z() - start[0];
                    SableSailing.LOGGER.info("Raft sailed {} blocks, moving at {}", sailed, ship[0].velocity());
                    require(helper, sailed > 5, "Should sail south, but went " + sailed + " blocks");
                })
                .thenSucceed();
    }

    /** Drops a block of iron onto a sail lying flat, and reports how far above the sail it ends up. */
    private static void dropOntoSail(GameTestHelper helper, boolean letOutAgain, Consumer<Double> check) {
        clearShips(helper);
        BlockPos winchPos = new BlockPos(10, 10, 20);
        BlockPos motor = winchPos.below();
        BlockPos iron = new BlockPos(14, 13, 20);
        fill(helper, new BlockPos(11, 10, 17), new BlockPos(17, 10, 23), sail().setValue(SailBlock.FACING, Direction.UP));
        helper.setBlock(winchPos, SailingRegistry.HALYARD_WINCH.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
        helper.setBlock(motor, AllBlocks.CREATIVE_MOTOR.getDefaultState().setValue(CreativeMotorBlock.FACING, Direction.UP));
        drive(helper.getLevel(), helper.absolutePos(motor), 0);
        HalyardWinchBlockEntity winch = helper.getBlockEntity(winchPos);
        Ship[] ship = new Ship[1];
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecuteAfter(3, () -> {
            requireNoError(helper, winch);
            drive(helper.getLevel(), helper.absolutePos(motor), -16);
        }).thenExecuteAfter(30, () -> {
            require(helper, winch.isSet() && winch.openness(1) < 0.9, "The sail isn't part-way in");
            drive(helper.getLevel(), helper.absolutePos(motor), letOutAgain ? FAST : 0);
        });
        if (letOutAgain) {
            sequence.thenExecuteAfter(15, () -> requireEqual(helper, winch.openness(1), 1f, "Openness"));
        }
        sequence.thenExecuteAfter(2, () -> {
            helper.setBlock(iron, Blocks.IRON_BLOCK);
            ship[0] = launch(helper, iron);
        }).thenExecuteAfter(40, () -> {
            double height = ship[0].level.logicalPose().position().y() - helper.absolutePos(winchPos).getY();
            SableSailing.LOGGER.info("Iron came to {} blocks above the sail", height);
            check.accept(height);
        }).thenSucceed();
    }

    @GameTest(template = ARENA, batch = "drop_part_furled")
    public static void shipsPassPartFurledSail(GameTestHelper helper) {
        dropOntoSail(helper, false, height -> require(helper, height < 0, "Stopped " + height + " above a sail that is part-way in"));
    }

    @GameTest(template = ARENA, batch = "drop_set")
    public static void shipsBumpIntoSetSail(GameTestHelper helper) {
        dropOntoSail(helper, true, height -> require(helper, height > 0, "Fell " + -height + " below a set sail"));
    }

    // On bearings

    private static final BlockPos BEARING = new BlockPos(20, 16, 20);

    /** A winch on top of a bearing, with its sail out to the east and a motor below to turn it through the bearing. */
    private static void buildOnBearing(GameTestHelper helper, BlockState bearing) {
        helper.setBlock(BEARING.below(), AllBlocks.CREATIVE_MOTOR.getDefaultState()
                .setValue(CreativeMotorBlock.FACING, Direction.UP));
        drive(helper.getLevel(), helper.absolutePos(BEARING.below()), 0);
        helper.setBlock(BEARING, bearing.setValue(BlockStateProperties.FACING, Direction.UP));
        BlockPos winch = BEARING.above();
        fill(helper, winch.east(), winch.offset(5, 3, 0), sail());
        helper.setBlock(winch, SailingRegistry.HALYARD_WINCH.get().defaultBlockState()
                .setValue(BlockStateProperties.FACING, Direction.EAST)
                .setValue(DirectionalAxisKineticBlock.AXIS_ALONG_FIRST_COORDINATE, true));
    }

    public static Object call(Object target, String method) {
        try {
            return target.getClass().getMethod(method).invoke(target);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Turns Simulated's swivel bearing as its cogwheel would. */
    public static void turnSwivel(BlockEntity bearing, double degrees) {
        try {
            for (String name : new String[]{"lastTargetAngleDegrees", "targetAngleDegrees"}) {
                Field angle = bearing.getClass().getDeclaredField(name);
                angle.setAccessible(true);
                angle.setDouble(bearing, degrees);
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
    }

    /**
     * Finds the ship that the bearing is aboard now. Sable may turn the hull into a new ship when the bearing takes blocks off
     * it, depending on where in the world it is.
     */
    private static Ship findSwivelShip(GameTestHelper helper, Block bearing) {
        for (SubLevel level : SubLevelContainer.getContainer(helper.getLevel()).getAllSubLevels()) {
            BoundingBox3ic box = level.getPlot().getBoundingBox();
            for (BlockPos pos : BlockPos.betweenClosed(box.minX(), box.minY(), box.minZ(), box.maxX(), box.maxY(), box.maxZ())) {
                if (helper.getLevel().getBlockState(pos).is(bearing)) {
                    return new Ship((ServerSubLevel) level, pos.subtract(helper.absolutePos(BEARING)));
                }
            }
        }
        throw new IllegalStateException("The ship is gone");
    }

    /** Sets a sail on a swivel bearing aboard a ship, turned to an angle, in a wind from the north. */
    private static void swivel(GameTestHelper helper, double degrees, Consumer<Vector3d> check) {
        BlockPos hull = BEARING.below(2);
        fill(helper, hull.offset(-3, 0, -3), hull.offset(3, 0, 3), Blocks.IRON_BLOCK.defaultBlockState());
        superGlue(helper, hull.offset(-3, 0, -3), hull.offset(3, 0, 3));
        superGlue(helper, hull, BEARING);
        Block swivelBearing = BuiltInRegistries.BLOCK.get(ResourceLocation.parse("simulated:swivel_bearing"));
        buildOnBearing(helper, swivelBearing.defaultBlockState());
        blow(helper, 0);
        Level level = helper.getLevel();
        Ship[] ship = new Ship[1];
        HalyardWinchBlockEntity[] winch = new HalyardWinchBlockEntity[1];
        Vector3d before = new Vector3d();
        GameTestSequence sequence = helper.startSequence().thenExecuteAfter(2, () -> {
            ship[0] = launch(helper, hull);
            BlockEntity bearing = level.getBlockEntity(ship[0].at(helper, BEARING));
            call(bearing, "assemble");
            winch[0] = (HalyardWinchBlockEntity) level.getBlockEntity(((BlockPos) call(bearing, "getPlatePos")).above());
        }).thenExecuteAfter(2, () -> ship[0] = findSwivelShip(helper, swivelBearing));
        for (int i = 1; i <= 6; i++) {
            double angle = degrees * i / 6;
            sequence.thenExecuteAfter(1, () -> turnSwivel(level.getBlockEntity(ship[0].at(helper, BEARING)), angle));
        }
        sequence.thenExecuteAfter(4, () -> {
            before.set(ship[0].velocity());
            winch[0].assemble();
            requireNoError(helper, winch[0]);
            requireEqual(helper, size(winch[0]), SAIL_SIZE, "Sail size on the bearing");
        }).thenExecuteAfter(6, () -> {
            Vector3d gained = ship[0].velocity().sub(before);
            ServerSubLevel rotor = (ServerSubLevel) Sable.HELPER.getContaining(winch[0]);
            SableSailing.LOGGER.info("Swivel turned {}: hull gained {}, sail faces {}, hull faces {}", degrees, gained,
                    rotor.logicalPose().transformNormal(new Vector3d(0, 0, 1)), ship[0].level.logicalPose().transformNormal(new Vector3d(0, 0, 1)));
            require(helper, gained.y < 0, "The ship should still be falling");
            check.accept(gained);
            drive(level, ship[0].at(helper, BEARING.below()), -FAST);
        }).thenWaitUntil(() -> require(helper, winch[0].isFurled(), "Power through the bearing should furl the sail"))
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "swivel_square")
    public static void sailOnSwivelPushesShip(GameTestHelper helper) {
        swivel(helper, 0, gained -> require(helper, gained.z > 0.05, "Should be pushed south, but gained " + gained));
    }

    @GameTest(template = ARENA, batch = "swivel_edge_on")
    public static void sailTurnedEdgeOnDoesNot(GameTestHelper helper) {
        swivel(helper, 90, gained -> require(helper, Math.abs(gained.z) < 0.03, "Should only fall, but gained " + gained));
    }

    /** Create's bearings carry the winch off without its set sail. It has to be usable again once it is put back. */
    @GameTest(template = ARENA)
    public static void winchRecoversFromMechanicalBearing(GameTestHelper helper) {
        buildOnBearing(helper, AllBlocks.MECHANICAL_BEARING.getDefaultState());
        MechanicalBearingBlockEntity bearing = helper.getBlockEntity(BEARING);
        helper.startSequence().thenExecuteAfter(2, () -> helper.<HalyardWinchBlockEntity>getBlockEntity(BEARING.above()).assemble())
                .thenExecuteAfter(2, bearing::assemble)
                .thenExecuteAfter(2, () -> requireEqual(helper, count(helper, AllBlocks.SAIL.get()), SAIL_SIZE, "Sails put back"))
                .thenExecute(bearing::disassemble)
                .thenExecuteAfter(2, () -> {
                    HalyardWinchBlockEntity winch = helper.getBlockEntity(BEARING.above());
                    winch.toggleAssembled(helper.makeMockPlayer(GameType.SURVIVAL));
                    requireNoError(helper, winch);
                    requireEqual(helper, size(winch), SAIL_SIZE, "Sail size");
                }).thenSucceed();
    }

    /** A bearing on its side tips the furled sail over, which then has to come out lying flat. */
    @GameTest(template = ARENA)
    public static void furledSailTipsOverOnBearing(GameTestHelper helper) {
        HalyardWinchBlockEntity winch = placeSailAndWinch(helper);
        BlockState red = AllBlocks.DYED_SAILS.get(DyeColor.RED).getDefaultState();
        helper.setBlock(BOTTOM_RIGHT, red.setValue(SailBlock.FACING, Direction.NORTH));
        BlockPos bearingPos = WINCH.east();
        helper.startSequence().thenExecuteAfter(2, winch::assemble).thenExecute(() -> placeMotor(helper, -FAST))
                .thenExecuteAfter(15, () -> {
                    require(helper, winch.isFurled(), "Not furled");
                    helper.destroyBlock(MOTOR);
                    helper.setBlock(bearingPos, AllBlocks.MECHANICAL_BEARING.getDefaultState()
                            .setValue(BlockStateProperties.FACING, Direction.WEST));
                }).thenExecuteAfter(2, () -> {
                    // All at once, as the bearing has no power and so would set the sail straight back down.
                    helper.<MechanicalBearingBlockEntity>getBlockEntity(bearingPos).assemble();
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 0, "Rolls left behind");
                    ControlledContraptionEntity turning = helper.getEntities(AllEntityTypes.CONTROLLED_CONTRAPTION.get()).getFirst();
                    turning.setAngle(90);
                    turning.disassemble();
                }).thenExecuteAfter(2, () -> {
                    requireEqual(helper, count(helper, SailingRegistry.FURLED_SAIL.get()), 5, "Rolls put back");
                    placeMotor(helper, FAST);
                }).thenExecuteAfter(15, () -> {
                    HalyardWinchBlockEntity tipped = helper.getBlockEntity(WINCH);
                    requireEqual(helper, size(tipped), SAIL_SIZE, "Sail size");
                    tipped.unpackSail();
                    BlockPos corner = WINCH.offset(2, 0, -4);
                    for (BlockPos pos : BlockPos.betweenClosed(WINCH.offset(-2, 0, -4), WINCH.offset(2, 0, -1))) {
                        requireEqual(helper, helper.getBlockState(pos), (pos.equals(corner) ? red : sail())
                                .setValue(SailBlock.FACING, Direction.UP), "Sail at " + pos);
                    }
                }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void pickingUpSailUnlocksWinch(GameTestHelper helper) {
        InventoryChangeTrigger.TriggerInstance trigger = (InventoryChangeTrigger.TriggerInstance) helper.getLevel().getServer()
                .getAdvancements().get(SableSailing.rl("recipes/halyard_winch")).value().criteria().get("has_item").triggerInstance();
        for (ItemStack stack : List.of(AllBlocks.SAIL_FRAME.asStack(), AllBlocks.SAIL.asStack())) {
            Player player = helper.makeMockPlayer(GameType.SURVIVAL);
            player.getInventory().add(stack.copy());
            require(helper, trigger.matches(player.getInventory(), stack, 0, 35, 1), stack + " doesn't unlock the recipe");
        }
        helper.succeed();
    }

    // Flagpoles

    @GameTest(template = ARENA)
    public static void flagpoleWontGrowIntoMob(GameTestHelper helper) {
        BlockPos foot = new BlockPos(20, 2, 20);
        helper.setBlock(foot.below(), Blocks.STONE);
        helper.setBlock(foot, SailingRegistry.FLAGPOLE.get());
        Entity mob = helper.spawnWithNoFreeWill(EntityType.COW, foot.above());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.startSequence().thenExecuteAfter(2, () -> {
            use(helper, foot, player, SailingRegistry.FLAGPOLE.toStack());
            requireEqual(helper, count(helper, SailingRegistry.FLAGPOLE.get()), 1, "Pole height with a cow on top");
            mob.discard();
        }).thenExecuteAfter(2, () -> {
            use(helper, foot, player, SailingRegistry.FLAGPOLE.toStack());
            requireEqual(helper, count(helper, SailingRegistry.FLAGPOLE.get()), 2, "Pole height");
        }).thenSucceed();
    }

    @GameTest(template = ARENA)
    public static void flagpoleStacksAndFliesBanners(GameTestHelper helper) {
        BlockPos foot = new BlockPos(20, 2, 20);
        helper.setBlock(foot, SailingRegistry.FLAGPOLE.get());
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        use(helper, foot, player, SailingRegistry.FLAGPOLE.toStack(2));
        use(helper, foot, player, SailingRegistry.FLAGPOLE.toStack(1));
        requireEqual(helper, count(helper, SailingRegistry.FLAGPOLE.get()), 3, "Pole height");
        helper.assertBlockProperty(foot, FlagpoleBlock.TOP, false);
        helper.assertBlockProperty(foot.above(2), FlagpoleBlock.TOP, true);

        use(helper, foot.above(), player, new ItemStack(Items.RED_BANNER));
        FlagpoleBlockEntity pole = helper.getBlockEntity(foot.above());
        require(helper, pole.getBanner().is(Items.RED_BANNER), "The banner wasn't raised");
        use(helper, foot.above(), player, ItemStack.EMPTY);
        require(helper, pole.getBanner().isEmpty() && player.getInventory().contains(new ItemStack(Items.RED_BANNER)),
                "The banner wasn't taken down");

        pole.setBanner(new ItemStack(Items.BLUE_BANNER));
        helper.getLevel().destroyBlock(helper.absolutePos(foot.above()), true);
        helper.assertItemEntityPresent(Items.BLUE_BANNER, foot.above(), 2);
        helper.succeed();
    }

    private static void use(GameTestHelper helper, BlockPos pos, Player player, ItemStack held) {
        player.getInventory().clearContent();
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        helper.useBlock(pos, player);
    }

    private SailTests() {
    }
}
