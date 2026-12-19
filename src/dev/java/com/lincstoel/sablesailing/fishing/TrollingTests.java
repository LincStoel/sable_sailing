package com.lincstoel.sablesailing.fishing;

import static com.lincstoel.sablesailing.sail.SailTests.clearShips;
import static com.lincstoel.sablesailing.sail.SailTests.fill;
import static com.lincstoel.sablesailing.sail.SailTests.launch;
import static com.lincstoel.sablesailing.sail.SailTests.require;
import static com.lincstoel.sablesailing.sail.SailTests.superGlue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.sail.SailTests.Ship;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import org.joml.Vector3d;

/**
 * Fishing from a plank raft on the pool from the hull tests. The angler is a stand-in that doesn't move by itself, so
 * each test puts it where it should be every tick and tells Sable it is aboard, as Sable does for a real player.
 */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class TrollingTests {
    private static final String ARENA = "arena";
    private static final BlockPos MIDDLE = new BlockPos(20, 9, 20);
    /** Where bobbers are dropped into the water, ten blocks astern of the raft's middle. */
    private static final Vec3 ASTERN = new Vec3(20.5, 9.5, 10.5);

    private static void buildRaft(GameTestHelper helper) {
        clearShips(helper);
        fill(helper, new BlockPos(0, 0, 0), new BlockPos(39, 10, 39), Blocks.GLASS.defaultBlockState());
        fill(helper, new BlockPos(1, 1, 1), new BlockPos(38, 8, 38), Blocks.WATER.defaultBlockState());
        fill(helper, new BlockPos(1, 9, 1), new BlockPos(38, 22, 38), Blocks.AIR.defaultBlockState());
        fill(helper, MIDDLE.offset(-2, 0, -2), MIDDLE.offset(2, 0, 2), Blocks.SPRUCE_PLANKS.defaultBlockState());
        superGlue(helper, MIDDLE.offset(-2, 0, -2), MIDDLE.offset(2, 1, 2));
    }

    private static Player angler(GameTestHelper helper) {
        Player angler = helper.makeMockPlayer(GameType.SURVIVAL);
        angler.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.FISHING_ROD));
        return angler;
    }

    /** Stands the angler on the raft's deck, the given number of blocks forward of its middle. */
    private static void standOn(GameTestHelper helper, Player angler, Ship ship, double forward) {
        Vec3 deck = Vec3.atBottomCenterOf(ship.at(helper, MIDDLE.above())).add(0, 0, forward);
        ((EntityMovementExtension) angler).sable$setTrackingSubLevel(ship.level());
        angler.setPos(ship.level().logicalPose().transformPosition(deck));
    }

    /** Holds the angler aboard, but somewhere other than the deck. */
    private static void holdAboard(Player angler, Ship ship, Vec3 at) {
        ((EntityMovementExtension) angler).sable$setTrackingSubLevel(ship.level());
        angler.setPos(at);
    }

    private static FishingHook cast(GameTestHelper helper, Player angler, Vec3 where) {
        FishingHook hook = new FishingHook(angler, helper.getLevel(), 0, 0);
        hook.setPos(helper.absoluteVec(where));
        hook.setDeltaMovement(Vec3.ZERO);
        helper.getLevel().addFreshEntity(hook);
        return hook;
    }

    /** Keeps the ship going straight ahead at a steady speed, in blocks per second. */
    private static void sail(Ship ship, double speed) {
        RigidBodyHandle body = RigidBodyHandle.of(ship.level());
        Vector3d velocity = ship.velocity();
        body.addLinearAndAngularVelocity(new Vector3d(-velocity.x, 0, speed - velocity.z),
                body.getAngularVelocity(new Vector3d()).negate());
    }

    private static float requireLine(GameTestHelper helper, Entity hook) {
        require(helper, hook.hasData(SailingRegistry.LINE_LENGTH), "the bobber should have a line once it lands");
        return hook.getData(SailingRegistry.LINE_LENGTH);
    }

    /** Throws a bobber of some kind into the water at a place in the test. */
    interface Caster {
        Entity cast(GameTestHelper helper, Player angler, Vec3 where);
    }

    @GameTest(template = ARENA, batch = "troll_behind", timeoutTicks = 400)
    public static void bobberTrailsBehindShip(GameTestHelper helper) {
        trailsBehindShip(helper, new ItemStack(Items.FISHING_ROD), TrollingTests::cast);
    }

    /** The same with a Starcatcher rod, if Starcatcher is there. */
    @GameTest(template = ARENA, batch = "troll_starcatcher", timeoutTicks = 400)
    public static void starcatcherBobberTrailsBehindShip(GameTestHelper helper) {
        if (!ModList.get().isLoaded("starcatcher")) {
            helper.succeed();
            return;
        }
        trailsBehindShip(helper, StarcatcherBobber.rod(), StarcatcherBobber::cast);
    }

    private static void trailsBehindShip(GameTestHelper helper, ItemStack rod, Caster caster) {
        buildRaft(helper);
        Ship[] ship = new Ship[1];
        Player angler = angler(helper);
        angler.setItemInHand(InteractionHand.MAIN_HAND, rod);
        Entity[] hook = new Entity[1];
        float[] length = new float[1];
        double[] start = new double[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(60)
                .thenExecute(() -> {
                    standOn(helper, angler, ship[0], 0);
                    hook[0] = caster.cast(helper, angler, ASTERN);
                })
                .thenExecuteFor(30, () -> standOn(helper, angler, ship[0], 0))
                .thenExecute(() -> {
                    length[0] = requireLine(helper, hook[0]);
                    start[0] = hook[0].getZ();
                })
                .thenExecuteFor(60, () -> {
                    sail(ship[0], 4);
                    standOn(helper, angler, ship[0], 0);
                })
                .thenExecute(() -> {
                    require(helper, !hook[0].isRemoved(), "the line snapped in open water");
                    double reach = FishingLine.reach(angler.position(), hook[0].position());
                    require(helper, reach <= length[0] + 0.3,
                            "the bobber is " + reach + " blocks from the angler, on a line " + length[0] + " long");
                    double towed = hook[0].getZ() - start[0];
                    require(helper, towed >= 6, "the bobber was only towed " + towed + " blocks");
                    hook[0].discard();
                })
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "troll_snag", timeoutTicks = 400)
    public static void lineSnapsOnSnag(GameTestHelper helper) {
        buildRaft(helper);
        // Across the water between the bobber and the raft.
        fill(helper, new BlockPos(15, 8, 13), new BlockPos(25, 10, 13), Blocks.GLASS.defaultBlockState());
        Ship[] ship = new Ship[1];
        Player angler = angler(helper);
        FishingHook[] hook = new FishingHook[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(60)
                .thenExecute(() -> {
                    standOn(helper, angler, ship[0], 0);
                    hook[0] = cast(helper, angler, ASTERN);
                })
                .thenExecuteFor(30, () -> standOn(helper, angler, ship[0], 0))
                .thenExecute(() -> requireLine(helper, hook[0]))
                .thenExecuteFor(40, () -> {
                    if (!hook[0].isRemoved()) {
                        holdAboard(angler, ship[0], angler.position().add(0, 0, 0.3));
                    }
                })
                .thenExecute(() -> require(helper, hook[0].isRemoved(), "the line held though the bobber was caught"))
                .thenSucceed();
    }

    /** The bobber lies off the bow, and the angler goes astern, so that the line drags it into the raft. */
    @GameTest(template = ARENA, batch = "troll_ship_snag", timeoutTicks = 400)
    public static void shipItselfSnagsLine(GameTestHelper helper) {
        buildRaft(helper);
        Ship[] ship = new Ship[1];
        Player angler = angler(helper);
        FishingHook[] hook = new FishingHook[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(60)
                .thenExecute(() -> {
                    standOn(helper, angler, ship[0], -2);
                    hook[0] = cast(helper, angler, new Vec3(20.5, 9.5, 27.5));
                })
                .thenExecuteFor(30, () -> standOn(helper, angler, ship[0], -2))
                .thenExecute(() -> requireLine(helper, hook[0]))
                .thenExecuteFor(40, () -> {
                    if (!hook[0].isRemoved()) {
                        holdAboard(angler, ship[0], angler.position().add(0, 0, -0.3));
                    }
                })
                .thenExecute(() -> require(helper, hook[0].isRemoved(), "the line held though the raft was in its way"))
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "troll_ashore", timeoutTicks = 300)
    public static void ashoreAsEver(GameTestHelper helper) {
        buildRaft(helper);
        Player angler = angler(helper);
        angler.setPos(helper.absoluteVec(new Vec3(20.5, 11, 20.5)));
        FishingHook[] hook = new FishingHook[1];
        double[] start = new double[1];
        helper.startSequence()
                .thenExecuteAfter(2, () -> hook[0] = cast(helper, angler, ASTERN))
                .thenIdle(30)
                .thenExecute(() -> start[0] = hook[0].getZ())
                .thenExecuteFor(30, () -> angler.setPos(angler.position().add(0, 0, 0.3)))
                .thenExecute(() -> {
                    require(helper, !hook[0].hasData(SailingRegistry.LINE_LENGTH), "a bobber cast ashore got a line");
                    double moved = Math.abs(hook[0].getZ() - start[0]);
                    require(helper, moved < 0.5, "a bobber cast ashore was pulled " + moved + " blocks");
                    hook[0].discard();
                })
                .thenSucceed();
    }

    @GameTest(template = ARENA, batch = "troll_catch", timeoutTicks = 300)
    public static void catchKeepsUpWithShip(GameTestHelper helper) {
        buildRaft(helper);
        Ship[] ship = new Ship[1];
        Player angler = angler(helper);
        helper.startSequence()
                .thenExecuteAfter(2, () -> ship[0] = launch(helper, MIDDLE))
                .thenIdle(60)
                .thenExecuteFor(30, () -> {
                    sail(ship[0], 4);
                    standOn(helper, angler, ship[0], 0);
                })
                .thenExecute(() -> {
                    ItemEntity fish = new ItemEntity(helper.getLevel(), angler.getX(), angler.getY(), angler.getZ() - 10,
                            new ItemStack(Items.COD));
                    fish.setDeltaMovement(Vec3.ZERO);
                    TrollingLine.throwToDeck(fish, angler);
                    Vec3 thrown = fish.getDeltaMovement();
                    require(helper, Math.abs(thrown.z - 0.2) < 0.03 && Math.abs(thrown.x) < 0.03,
                            "a catch thrown aboard a ship sailing at 0.2 blocks a tick should go as fast, not " + thrown);
                })
                .thenSucceed();
    }

    private TrollingTests() {
    }
}
