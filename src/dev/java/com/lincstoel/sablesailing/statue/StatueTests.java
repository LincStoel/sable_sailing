package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.statue.StatueBlockEntity.Part;
import java.util.List;
import java.util.function.BiPredicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.inventory.GrindstoneMenu;
import net.minecraft.world.inventory.StonecutterMenu;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.StonecutterRecipe;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;
import static com.lincstoel.sablesailing.sail.SailTests.require;

/** A statue placed on a block of stone in an empty arena, and used as a player would. */
@GameTestHolder(SableSailing.MOD_ID)
@PrefixGameTestTemplate(false)
public final class StatueTests {
    private static final String ARENA = "arena";
    private static final BlockPos SUPPORT = new BlockPos(20, 10, 20);
    /** The lower block, on top of the support. */
    private static final BlockPos BASE = SUPPORT.above();
    private static final BlockPos UPPER = BASE.above();

    /** A player beside the statue, holding {@code stack}, looking along {@code yaw} as Minecraft measures it. */
    private static Player player(GameTestHelper helper, ItemStack stack, float yaw) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(helper.absoluteVec(Vec3.atBottomCenterOf(BASE.east(2))));
        player.setYRot(yaw);
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        return player;
    }

    /** Places a statue on a face of the support block. */
    private static StatueBlockEntity place(GameTestHelper helper, Direction face, float yaw) {
        return place(helper, face, yaw, StatueItem.blank(1, StatueModel.PLAYER));
    }

    private static StatueBlockEntity place(GameTestHelper helper, Direction face, float yaw, ItemStack stack) {
        return place(helper, SUPPORT, face, yaw, stack);
    }

    /** Places a statue on a face of a block of stone at {@code on}. */
    private static StatueBlockEntity place(GameTestHelper helper, BlockPos on, Direction face, float yaw,
            ItemStack stack) {
        helper.setBlock(on, Blocks.STONE);
        Player player = player(helper, stack, yaw);
        BlockPos support = helper.absolutePos(on);
        Vec3 at = Vec3.atCenterOf(support).add(Vec3.atLowerCornerOf(face.getNormal()).scale(0.5));
        player.getMainHandItem().useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(at, face, support, false)));
        return helper.getLevel().getBlockEntity(helper.absolutePos(on.relative(face)))
                instanceof StatueBlockEntity statue ? statue : null;
    }

    /** Right-clicks a point of the statue, given within the lower block, as the server would handle it. */
    private static void click(GameTestHelper helper, Player player, Vec3 within) {
        click(helper, player, BASE, within);
    }

    /** Right-clicks a point of the statue whose platform's block is at {@code base}. */
    private static void click(GameTestHelper helper, Player player, BlockPos base, Vec3 within) {
        BlockPos pos = helper.absolutePos(base);
        Vec3 at = Vec3.atLowerCornerOf(pos).add(within);
        BlockHitResult hit = new BlockHitResult(at, Direction.EAST, pos, false);
        BlockState state = helper.getLevel().getBlockState(pos);
        ItemInteractionResult result = state.useItemOn(player.getMainHandItem(), helper.getLevel(), player,
                InteractionHand.MAIN_HAND, hit);
        if (result == ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) {
            state.useWithoutItem(helper.getLevel(), player, hit);
        }
    }

    /** On the platform's top, by the edge. */
    private static final Vec3 PLATFORM = new Vec3(0.5, 0.04, 0.1);
    /** On the figure's legs. */
    private static final Vec3 LEGS = new Vec3(0.5, 0.6, 0.5);

    private static void requireEqual(GameTestHelper helper, Object actual, Object expected, String what) {
        require(helper, expected.equals(actual), what + " should be " + expected + " but is " + actual);
    }

    private static void requireEqual(GameTestHelper helper, ItemStack actual, ItemStack expected, String what,
            BiPredicate<ItemStack, ItemStack> same) {
        require(helper, same.test(actual, expected), what + " should be " + expected + " " + expected.getComponentsPatch()
                + " but is " + actual + " " + actual.getComponentsPatch());
    }

    @GameTest(template = ARENA)
    public static void standsTwoBlocksTallFacingThePlacer(GameTestHelper helper) {
        // Looking east, at -90 degrees, so it should face west.
        StatueBlockEntity statue = place(helper, Direction.UP, -90);
        require(helper, statue != null, "No statue was placed");
        BlockState upper = helper.getBlockState(UPPER);
        require(helper, upper.is(SailingRegistry.STATUE.get()) && upper.getValue(StatueBlock.SEGMENT) == 1
                && upper.getValue(StatueBlock.TOP), "Upper block is " + upper);
        require(helper, !helper.getBlockState(BASE).getValue(StatueBlock.TOP), "The base is the top");
        requireEqual(helper, statue.getPose().yaw(), -90f, "Yaw");
        require(helper, statue.rig().touchesBase(), "Placed standing off its platform");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void standsOutFromAWall(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.NORTH, 0);
        require(helper, statue != null, "No statue was placed");
        requireEqual(helper, statue.facing(), Direction.NORTH, "Facing");
        helper.assertBlockPresent(SailingRegistry.STATUE.get(), SUPPORT.north(2));
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void needsRoomForBothBlocks(GameTestHelper helper) {
        helper.setBlock(UPPER, Blocks.STONE);
        place(helper, Direction.UP, 0);
        helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), BASE);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void copiesLooksOntoEachPartSeparately(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.UP, 0);
        Player player = player(helper, new ItemStack(Items.OAK_PLANKS, 2), 0);
        click(helper, player, PLATFORM);
        requireEqual(helper, statue.look(Part.PLATFORM), Blocks.OAK_PLANKS.defaultBlockState(), "Platform");
        requireEqual(helper, statue.look(Part.FIGURE), StatueBlockEntity.FIGURE, "Figure");
        requireEqual(helper, player.getMainHandItem().getCount(), 1, "Planks left");

        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.GOLD_BLOCK));
        click(helper, player, LEGS);
        requireEqual(helper, statue.look(Part.FIGURE), Blocks.GOLD_BLOCK.defaultBlockState(), "Figure");

        // Not every block will do: only whole ones.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.OAK_SLAB));
        click(helper, player, PLATFORM);
        requireEqual(helper, statue.look(Part.PLATFORM), Blocks.OAK_PLANKS.defaultBlockState(), "Platform");

        // Create's wrench takes the gold back off, and gives it back.
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        BlockPos pos = helper.absolutePos(BASE);
        SailingRegistry.STATUE.get().onWrenched(statue.getBlockState(), new UseOnContext(helper.getLevel(),
                player, InteractionHand.MAIN_HAND, ItemStack.EMPTY,
                new BlockHitResult(Vec3.atLowerCornerOf(pos).add(LEGS), Direction.EAST, pos, false)));
        requireEqual(helper, statue.look(Part.FIGURE), StatueBlockEntity.FIGURE, "Figure after the wrench");
        require(helper, player.getInventory().countItem(Items.GOLD_BLOCK) == 1, "The gold block wasn't given back");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void wearsAndHoldsLikeAnArmorStand(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.UP, 0);
        Player player = player(helper, new ItemStack(Items.IRON_HELMET), 0);
        click(helper, player, LEGS);
        requireEqual(helper, statue.getItem(EquipmentSlot.HEAD).getItem(), Items.IRON_HELMET, "Helmet");
        require(helper, player.getMainHandItem().isEmpty(), "The helmet is still in hand");

        // A carved pumpkin is worn, not copied.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.CARVED_PUMPKIN));
        click(helper, player, LEGS);
        requireEqual(helper, statue.getItem(EquipmentSlot.HEAD).getItem(), Items.CARVED_PUMPKIN, "Hat");
        require(helper, player.getInventory().countItem(Items.IRON_HELMET) == 1, "The helmet wasn't given back");
        requireEqual(helper, statue.look(Part.FIGURE), StatueBlockEntity.FIGURE, "Figure");

        // Anything else goes in the hand nearest the click. Facing north, toward the placer, its right hand is east.
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_SWORD));
        click(helper, player, new Vec3(0.9, 0.85, 0.5));
        requireEqual(helper, statue.getItem(EquipmentSlot.MAINHAND).getItem(), Items.IRON_SWORD, "Main hand");

        // Sneaking with an empty hand takes off what is nearest: here, the hat.
        player.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        player.setShiftKeyDown(true);
        click(helper, player, new Vec3(0.5, 1.9, 0.5));
        require(helper, statue.getItem(EquipmentSlot.HEAD).isEmpty(), "Still wearing the hat");
        require(helper, statue.hasItem(EquipmentSlot.MAINHAND), "Lost the sword");
        require(helper, player.getInventory().countItem(Items.CARVED_PUMPKIN) == 1, "The hat wasn't given back");
        helper.succeed();
    }

    /** A statue posed and dressed, with gold copied onto its figure and oak onto its platform. */
    private static StatueBlockEntity posedAndDressed(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.UP, 0);
        statue.setPose(leaning());
        statue.setItem(EquipmentSlot.HEAD, new ItemStack(Items.IRON_HELMET));
        statue.setLook(Part.FIGURE, Blocks.GOLD_BLOCK.defaultBlockState());
        statue.setLook(Part.PLATFORM, Blocks.OAK_PLANKS.defaultBlockState());
        return statue;
    }

    /** Leaning back with planted feet and an arm raised, which stands. */
    private static FigurePose leaning() {
        FigurePose pose = FigurePose.standing();
        pose.setAngles("hips", -30, 0, 0);
        pose.setAngles("left_leg", 30, 0, 0);
        pose.setAngles("right_leg", 30, 0, 0);
        pose.setAngles("right_arm", -150, 0, 0);
        return pose;
    }

    /** A statue item as one broken in {@link #posedAndDressed} would be. */
    private static ItemStack posedItem() {
        ItemStack stack = StatueItem.blank(1, StatueModel.PLAYER);
        StatueItem.setPose(stack, leaning());
        return stack;
    }

    @GameTest(template = ARENA)
    public static void breakingKeepsThePoseButDropsEverythingElse(GameTestHelper helper) {
        posedAndDressed(helper);
        helper.destroyBlock(UPPER);
        helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), BASE);
        helper.assertItemEntityPresent(Items.IRON_HELMET, BASE, 2);
        helper.assertItemEntityPresent(Items.GOLD_BLOCK, BASE, 2);
        helper.assertItemEntityPresent(Items.OAK_PLANKS, BASE, 2);
        List<ItemEntity> statues = helper.getEntities(EntityType.ITEM, BASE, 2).stream()
                .filter(item -> StatueItem.isStatue(item.getItem())).toList();
        requireEqual(helper, statues.size(), 1, "Statues dropped");
        ItemStack dropped = statues.getFirst().getItem();
        requireEqual(helper, dropped, posedItem(), "The dropped statue", ItemStack::isSameItemSameComponents);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void placingAPosedStatuePutsItsPoseBack(GameTestHelper helper) {
        // Placed by a player looking north, so it faces back towards them, south.
        StatueBlockEntity statue = place(helper, Direction.UP, 180, posedItem());
        FigurePose expected = leaning();
        expected.setYaw(statue.getPose().yaw());
        requireEqual(helper, statue.getPose(), expected, "Pose");
        requireEqual(helper, statue.getPose().yaw(), 0f, "Yaw");
        helper.succeed();
    }

    /** A player for menus, which want one on the server. Its inventory starts empty. */
    private static ServerPlayer serverPlayer(GameTestHelper helper) {
        ServerPlayer player = FakePlayerFactory.getMinecraft(helper.getLevel());
        player.getInventory().clearContent();
        return player;
    }

    /** A crafting table's menu, with {@code stacks} in the grid from the top left. */
    private static CraftingMenu crafting(ServerPlayer player, ItemStack... stacks) {
        CraftingMenu menu = new CraftingMenu(0, player.getInventory(),
                ContainerLevelAccess.create(player.level(), player.blockPosition()));
        for (int i = 0; i < stacks.length; i++) {
            menu.getSlot(1 + i).set(stacks[i]);
        }
        return menu;
    }

    /** Takes what's in a menu's slot onto the cursor, as a click would, and returns it. */
    private static ItemStack take(AbstractContainerMenu menu, int slot, Player player) {
        menu.clicked(slot, 0, ClickType.PICKUP, player);
        ItemStack taken = menu.getCarried();
        menu.setCarried(ItemStack.EMPTY);
        return taken;
    }

    @GameTest(template = ARENA)
    public static void craftingWithABlankStatueCopiesThePose(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        CraftingMenu menu = crafting(player, posedItem(), StatueItem.blank(1, StatueModel.PLAYER));

        ItemStack copy = take(menu, 0, player);
        require(helper, StatueItem.isStatue(copy), "Copying made " + copy);
        requireEqual(helper, StatueItem.pose(copy), StatueItem.pose(posedItem()), "The copy's pose");
        requireEqual(helper, menu.getSlot(1).getItem(), posedItem(), "What's left in the grid",
                ItemStack::isSameItemSameComponents);
        require(helper, menu.getSlot(2).getItem().isEmpty(), "The blank statue wasn't used up");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void twoPosedStatuesMakeNothing(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        ItemStack other = posedItem();
        FigurePose pose = StatueItem.pose(other);
        pose.setAngles("head", 30, 0, 0);
        StatueItem.setPose(other, pose);
        require(helper, crafting(player, posedItem(), other).getSlot(0).getItem().isEmpty(),
                "Two posed statues made something");
        require(helper, crafting(player, StatueItem.blank(1, StatueModel.PLAYER), StatueItem.blank(1, StatueModel.PLAYER)).getSlot(0).getItem().isEmpty(),
                "Two blank statues made something");
        require(helper, crafting(player, StatueItem.blank(1, StatueModel.PLAYER)).getSlot(0).getItem().isEmpty(),
                "A blank statue alone made something");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void craftingAStatueAloneClearsIt(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        CraftingMenu menu = crafting(player, posedItem());
        ItemStack cleared = take(menu, 0, player);
        requireEqual(helper, cleared, StatueItem.blank(1, StatueModel.PLAYER), "Cleared", ItemStack::matches);
        require(helper, menu.getSlot(1).getItem().isEmpty(), "The posed statue wasn't used up");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void aGrindstoneClearsStatues(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        GrindstoneMenu menu = new GrindstoneMenu(0, player.getInventory(),
                ContainerLevelAccess.create(player.level(), player.blockPosition()));
        ItemStack two = posedItem().copyWithCount(2);
        require(helper, menu.getSlot(0).mayPlace(two), "The grindstone won't take a posed statue");
        require(helper, !menu.getSlot(0).mayPlace(StatueItem.blank(1, StatueModel.PLAYER)), "The grindstone takes a blank statue");
        menu.getSlot(1).set(two);

        ItemStack cleared = take(menu, 2, player);
        requireEqual(helper, cleared, StatueItem.blank(2, StatueModel.PLAYER), "Cleared", ItemStack::matches);
        require(helper, menu.getSlot(1).getItem().isEmpty(), "The posed statues weren't used up");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void takesOnlyPosesThatStand(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.UP, 0);
        Player player = player(helper, ItemStack.EMPTY, 0);
        BlockPos pos = helper.absolutePos(BASE);

        FigurePose placed = statue.getPose().copy();
        FigurePose falling = FigurePose.standing();
        falling.setAngles("hips", 45, 0, 0);
        require(helper, !FigurePosePayload.apply(player, pos, falling), "Took a pose off the platform's edge");
        requireEqual(helper, statue.getPose(), placed, "Pose");

        FigurePose leaning = FigurePose.standing();
        leaning.setAngles("hips", -30, 0, 0);
        leaning.setAngles("left_leg", 30, 0, 0);
        leaning.setAngles("right_leg", 30, 0, 0);
        leaning.setAngles("right_arm", -150, 0, 0);
        require(helper, FigurePosePayload.apply(player, pos, leaning), "Refused a pose standing on its feet");
        requireEqual(helper, statue.getPose(), leaning, "Pose");

        // Only from close enough to reach it.
        player.setPos(player.position().add(20, 0, 0));
        require(helper, !FigurePosePayload.apply(player, pos, FigurePose.standing()), "Posed from out of reach");
        helper.succeed();
    }

    // --- Models, switched at a stonecutter ---

    /** A blank statue item carved as {@code model}. */
    private static ItemStack blank(StatueModel model) {
        return StatueItem.blank(1, model);
    }

    @GameTest(template = ARENA)
    public static void aStonecutterSwitchesTheModel(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        StonecutterMenu menu = new StonecutterMenu(0, player.getInventory(),
                ContainerLevelAccess.create(player.level(), player.blockPosition()));
        menu.getSlot(StonecutterMenu.INPUT_SLOT).set(posedItem());
        List<RecipeHolder<StonecutterRecipe>> recipes = menu.getRecipes();
        requireEqual(helper, recipes.size(), StatueModel.values().length, "Models to choose from");
        int creeper = -1;
        for (int i = 0; i < recipes.size(); i++) {
            ItemStack result = recipes.get(i).value().getResultItem(helper.getLevel().registryAccess());
            if (StatueItem.model(result) == StatueModel.CREEPER) {
                creeper = i;
            }
        }
        require(helper, creeper >= 0, "No creeper in the stonecutter");
        // Listed by name: the plain statue first, then the rest alphabetically.
        requireEqual(helper, StatueItem.model(recipes.getFirst().value()
                .getResultItem(helper.getLevel().registryAccess())), StatueModel.PLAYER, "The first listed");
        menu.clickMenuButton(player, creeper);
        ItemStack carved = take(menu, StonecutterMenu.RESULT_SLOT, player);
        requireEqual(helper, carved, blank(StatueModel.CREEPER), "Carved", ItemStack::matches);
        requireEqual(helper, carved.getHoverName().getString(), "Creeper Statue", "Its name");
        require(helper, menu.getSlot(StonecutterMenu.INPUT_SLOT).getItem().isEmpty(), "The statue wasn't used up");
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void anEndermanStandsThreeBlocksTall(GameTestHelper helper) {
        StatueBlockEntity statue = place(helper, Direction.UP, 0, blank(StatueModel.ENDERMAN));
        require(helper, statue != null, "No enderman was placed");
        requireEqual(helper, statue.model(), StatueModel.ENDERMAN, "Model");
        for (int i = 0; i < 3; i++) {
            BlockState state = helper.getBlockState(BASE.above(i));
            require(helper, state.is(SailingRegistry.STATUE.get()) && state.getValue(StatueBlock.SEGMENT) == i
                    && state.getValue(StatueBlock.TOP) == (i == 2), "Block " + i + " is " + state);
        }
        helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), BASE.above(3));

        // Breaking its head takes all three blocks, and gives back one enderman.
        helper.destroyBlock(BASE.above(2));
        for (int i = 0; i < 3; i++) {
            helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), BASE.above(i));
        }
        List<ItemEntity> statues = helper.getEntities(EntityType.ITEM, BASE, 3).stream()
                .filter(item -> StatueItem.isStatue(item.getItem())).toList();
        requireEqual(helper, statues.size(), 1, "Statues dropped");
        requireEqual(helper, statues.getFirst().getItem(), blank(StatueModel.ENDERMAN), "Dropped",
                ItemStack::isSameItemSameComponents);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void anEndermanNeedsRoomForAllThreeBlocks(GameTestHelper helper) {
        helper.setBlock(BASE.above(2), Blocks.STONE);
        place(helper, Direction.UP, 0, blank(StatueModel.ENDERMAN));
        helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), BASE);
        // A player fits.
        place(helper, Direction.UP, 0);
        helper.assertBlockPresent(SailingRegistry.STATUE.get(), UPPER);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void catsAndWolvesSitInOneBlock(GameTestHelper helper) {
        for (StatueModel model : List.of(StatueModel.CAT, StatueModel.WOLF)) {
            StatueBlockEntity statue = place(helper, Direction.UP, 0, blank(model));
            require(helper, statue != null, "No " + model + " was placed");
            require(helper, helper.getBlockState(BASE).getValue(StatueBlock.TOP), model + "'s base isn't its top");
            helper.assertBlockNotPresent(SailingRegistry.STATUE.get(), UPPER);
            require(helper, statue.getPose().isStraight(), model + " was placed posed");
            helper.destroyBlock(BASE);
        }
        helper.succeed();
    }

    /** What a statue carved as {@code model} does with {@code stack} clicked on its middle. */
    private static StatueBlockEntity offer(GameTestHelper helper, BlockPos on, StatueModel model, Item... items) {
        StatueBlockEntity statue = place(helper, on, Direction.UP, 0, blank(model));
        Player player = player(helper, ItemStack.EMPTY, 0);
        for (Item item : items) {
            player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item));
            click(helper, player, on.above(), new Vec3(0.5, 0.5, 0.5));
        }
        return statue;
    }

    @GameTest(template = ARENA)
    public static void eachModelWearsAndHoldsOnlyWhatItCan(GameTestHelper helper) {
        StatueBlockEntity creeper = offer(helper, SUPPORT, StatueModel.CREEPER, Items.IRON_HELMET, Items.IRON_SWORD);
        for (EquipmentSlot slot : StatueBlockEntity.SLOTS) {
            require(helper, !creeper.hasItem(slot), "The creeper has something in " + slot);
        }

        StatueBlockEntity villager = offer(helper, SUPPORT.east(4), StatueModel.VILLAGER, Items.IRON_HELMET,
                Items.EMERALD);
        require(helper, !villager.hasItem(EquipmentSlot.HEAD), "The villager wears a helmet");
        requireEqual(helper, villager.getItem(EquipmentSlot.MAINHAND).getItem(), Items.EMERALD, "Villager's hand");
        require(helper, !villager.hasItem(EquipmentSlot.OFFHAND), "The villager has a second hand");

        StatueBlockEntity pillager = offer(helper, SUPPORT.east(8), StatueModel.PILLAGER, Items.IRON_HELMET,
                Items.IRON_CHESTPLATE);
        requireEqual(helper, pillager.getItem(EquipmentSlot.HEAD).getItem(), Items.IRON_HELMET, "Pillager's helmet");
        require(helper, !pillager.hasItem(EquipmentSlot.CHEST), "The pillager wears a chestplate");

        StatueBlockEntity enderman = offer(helper, SUPPORT.south(4), StatueModel.ENDERMAN, Items.IRON_HELMET);
        require(helper, !enderman.hasItem(EquipmentSlot.HEAD), "The enderman wears a helmet");

        StatueBlockEntity wolf = offer(helper, SUPPORT.south(8), StatueModel.WOLF, Items.IRON_HELMET,
                Items.WOLF_ARMOR);
        require(helper, !wolf.hasItem(EquipmentSlot.HEAD), "The wolf wears a helmet");
        requireEqual(helper, wolf.getItem(EquipmentSlot.BODY).getItem(), Items.WOLF_ARMOR, "Wolf's armor");
        BlockPos wolfAt = SUPPORT.south(8).above();
        helper.destroyBlock(wolfAt);
        helper.assertItemEntityPresent(Items.WOLF_ARMOR, wolfAt, 2);

        StatueBlockEntity skeleton = offer(helper, SUPPORT.south(8).east(4), StatueModel.SKELETON,
                Items.IRON_CHESTPLATE, Items.BOW);
        requireEqual(helper, skeleton.getItem(EquipmentSlot.CHEST).getItem(), Items.IRON_CHESTPLATE, "Skeleton's armor");
        require(helper, skeleton.getItem(EquipmentSlot.MAINHAND).is(Items.BOW)
                || skeleton.getItem(EquipmentSlot.OFFHAND).is(Items.BOW), "The skeleton has no bow");
        helper.succeed();
    }

    /** A creeper statue's item, posed with its head turned. */
    private static ItemStack posedCreeper() {
        FigurePose pose = FigurePose.standing(StatueModel.CREEPER);
        pose.setAngles("head", 0, 40, 0);
        ItemStack stack = blank(StatueModel.CREEPER);
        StatueItem.setPose(stack, pose);
        return stack;
    }

    @GameTest(template = ARENA)
    public static void copyingAndClearingKeepTheModel(GameTestHelper helper) {
        ServerPlayer player = serverPlayer(helper);
        require(helper, crafting(player, posedCreeper(), StatueItem.blank(1, StatueModel.PLAYER)).getSlot(0).getItem()
                .isEmpty(), "A creeper's pose was copied onto a player");
        ItemStack copy = take(crafting(player, posedCreeper(), blank(StatueModel.CREEPER)), 0, player);
        requireEqual(helper, copy, posedCreeper(), "The copy", ItemStack::matches);
        ItemStack cleared = take(crafting(player, posedCreeper()), 0, player);
        requireEqual(helper, cleared, blank(StatueModel.CREEPER), "Cleared", ItemStack::matches);

        // Placing and breaking it keeps both.
        StatueBlockEntity statue = place(helper, Direction.UP, 0, posedCreeper());
        require(helper, statue != null && statue.model() == StatueModel.CREEPER, "Placed " + statue);
        // Broken at its platform, with drops, as a player would; the helper's own breaking drops nothing.
        helper.getLevel().destroyBlock(helper.absolutePos(BASE), true);
        List<ItemEntity> statues = helper.getEntities(EntityType.ITEM, BASE, 2).stream()
                .filter(item -> StatueItem.isStatue(item.getItem())).toList();
        requireEqual(helper, statues.size(), 1, "Statues dropped");
        requireEqual(helper, statues.getFirst().getItem(), posedCreeper(), "Dropped", ItemStack::isSameItemSameComponents);
        helper.succeed();
    }

    @GameTest(template = ARENA)
    public static void takesOnlyPosesOfItsOwnModel(GameTestHelper helper) {
        place(helper, Direction.UP, 0);
        Player player = player(helper, ItemStack.EMPTY, 0);
        require(helper, !FigurePosePayload.apply(player, helper.absolutePos(BASE),
                FigurePose.standing(StatueModel.CAT)), "A player statue took a cat's pose");
        helper.succeed();
    }
}
