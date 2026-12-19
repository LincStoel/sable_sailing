package com.lincstoel.sablesailing;

import com.lincstoel.sablesailing.statue.FigurePose;
import com.lincstoel.sablesailing.statue.StatueBlock;
import com.lincstoel.sablesailing.statue.StatueBlockEntity;
import com.lincstoel.sablesailing.statue.StatueItem;
import com.lincstoel.sablesailing.statue.StatueModel;
import com.lincstoel.sablesailing.statue.StatueRecipes;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlock;
import com.lincstoel.sablesailing.flagpole.FlagpoleBlockEntity;
import com.lincstoel.sablesailing.hull.BilgePumpBlock;
import com.lincstoel.sablesailing.hull.BilgePumpBlockEntity;
import com.lincstoel.sablesailing.sail.FurledSailBlock;
import com.lincstoel.sablesailing.sail.FurledSailBlockEntity;
import com.lincstoel.sablesailing.sail.HalyardWinchBlock;
import com.lincstoel.sablesailing.sail.HalyardWinchBlockEntity;
import com.lincstoel.sablesailing.sail.SailCanvasBlock;
import com.lincstoel.sablesailing.sail.SailContraption;
import com.lincstoel.sablesailing.sail.SailContraptionEntity;
import com.simibubi.create.api.contraption.BlockMovementChecks;
import com.simibubi.create.api.contraption.ContraptionType;
import com.simibubi.create.api.registry.CreateRegistries;
import com.simibubi.create.api.stress.BlockStressValues;
import dev.ryanhcode.sable.api.physics.force.ForceGroup;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleCraftingRecipeSerializer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.network.codec.NeoForgeStreamCodecs;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

public final class SailingRegistry {
    /** Blocks a Halyard Winch may take in along with a sail, which the wind passes by. */
    public static final TagKey<Block> SAIL_ACCESSORIES = BlockTags.create(SableSailing.rl("sail_accessories"));

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(SableSailing.MOD_ID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(SableSailing.MOD_ID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, SableSailing.MOD_ID);
    private static final DeferredRegister<EntityType<?>> ENTITIES =
            DeferredRegister.create(Registries.ENTITY_TYPE, SableSailing.MOD_ID);
    private static final DeferredRegister.DataComponents COMPONENTS =
            DeferredRegister.createDataComponents(Registries.DATA_COMPONENT_TYPE, SableSailing.MOD_ID);
    private static final DeferredRegister<RecipeSerializer<?>> RECIPE_SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, SableSailing.MOD_ID);
    private static final DeferredRegister<CreativeModeTab> TABS =
            DeferredRegister.create(Registries.CREATIVE_MODE_TAB, SableSailing.MOD_ID);
    private static final DeferredRegister<ContraptionType> CONTRAPTIONS =
            DeferredRegister.create(CreateRegistries.CONTRAPTION_TYPE, SableSailing.MOD_ID);
    private static final DeferredRegister<ForceGroup> FORCE_GROUPS =
            DeferredRegister.create(ForceGroups.REGISTRY_KEY, SableSailing.MOD_ID);
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS =
            DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, SableSailing.MOD_ID);

    public static final DeferredBlock<HalyardWinchBlock> HALYARD_WINCH = BLOCKS.registerBlock("halyard_winch",
            HalyardWinchBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.PODZOL).strength(1.5f, 6f)
                    .sound(SoundType.WOOD).noOcclusion());
    public static final DeferredBlock<FlagpoleBlock> FLAGPOLE = BLOCKS.registerBlock("flagpole",
            FlagpoleBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1f, 2f)
                    .sound(SoundType.WOOD).noOcclusion());
    public static final DeferredBlock<BilgePumpBlock> BILGE_PUMP = BLOCKS.registerBlock("bilge_pump",
            BilgePumpBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.COLOR_ORANGE).strength(2f, 6f)
                    .sound(SoundType.COPPER).noOcclusion());
    /** A posable figure on a platform, two blocks tall. Pistons can't move it, as they would split it in two. */
    public static final DeferredBlock<StatueBlock> STATUE = BLOCKS.registerBlock("statue",
            StatueBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.STONE).strength(1.5f, 6f)
                    .sound(SoundType.STONE).noOcclusion().pushReaction(PushReaction.BLOCK));
    /** A rolled-up stretch of sail. Only a winch places it, so it has no item. */
    public static final DeferredBlock<FurledSailBlock> FURLED_SAIL = BLOCKS.registerBlock("furled_sail",
            FurledSailBlock::new, BlockBehaviour.Properties.of().mapColor(MapColor.WOOL).strength(0.8f)
                    .sound(SoundType.WOOL).noOcclusion().noLootTable());
    /** How a Create sail is drawn while it is set: the cloth without its wooden frame. Never placed in a world. */
    public static final DeferredBlock<SailCanvasBlock> SAIL_CANVAS = BLOCKS.registerBlock("sail_canvas",
            SailCanvasBlock::new, BlockBehaviour.Properties.of().noOcclusion().noLootTable());
    /** The same for sails whose cloth is in the middle of the block, such as Simulated's symmetric sails. */
    public static final DeferredBlock<SailCanvasBlock> CENTERED_SAIL_CANVAS = BLOCKS.registerBlock("centered_sail_canvas",
            SailCanvasBlock::new, BlockBehaviour.Properties.of().noOcclusion().noLootTable());

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<HalyardWinchBlockEntity>> HALYARD_WINCH_BE =
            BLOCK_ENTITIES.register("halyard_winch", () -> BlockEntityType.Builder
                    .of(HalyardWinchBlockEntity::new, HALYARD_WINCH.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FurledSailBlockEntity>> FURLED_SAIL_BE =
            BLOCK_ENTITIES.register("furled_sail", () -> BlockEntityType.Builder
                    .of(FurledSailBlockEntity::new, FURLED_SAIL.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<FlagpoleBlockEntity>> FLAGPOLE_BE =
            BLOCK_ENTITIES.register("flagpole", () -> BlockEntityType.Builder
                    .of(FlagpoleBlockEntity::new, FLAGPOLE.get()).build(null));
    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<BilgePumpBlockEntity>> BILGE_PUMP_BE =
            BLOCK_ENTITIES.register("bilge_pump", () -> BlockEntityType.Builder
                    .of(BilgePumpBlockEntity::new, BILGE_PUMP.get()).build(null));

    public static final DeferredHolder<BlockEntityType<?>, BlockEntityType<StatueBlockEntity>> STATUE_BE =
            BLOCK_ENTITIES.register("statue", () -> BlockEntityType.Builder
                    .of(StatueBlockEntity::new, STATUE.get()).build(null));

    /** The pose a statue item keeps from when it was broken, without which way it faced. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<FigurePose>> FIGURE_POSE =
            COMPONENTS.registerComponentType("figure_pose", builder -> builder
                    .persistent(CompoundTag.CODEC.xmap(FigurePose::load, FigurePose::save))
                    .networkSynchronized(FigurePose.STREAM_CODEC));

    /** What a statue item is carved as, switched at a stonecutter; a player's when it is absent. */
    public static final DeferredHolder<DataComponentType<?>, DataComponentType<StatueModel>> STATUE_MODEL =
            COMPONENTS.registerComponentType("statue_model", builder -> builder
                    .persistent(StatueModel.CODEC)
                    .networkSynchronized(NeoForgeStreamCodecs.enumCodec(StatueModel.class)));

    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<StatueRecipes.Copying>>
            STATUE_COPYING = RECIPE_SERIALIZERS.register("statue_copying",
                    () -> new SimpleCraftingRecipeSerializer<>(StatueRecipes.Copying::new));
    public static final DeferredHolder<RecipeSerializer<?>, SimpleCraftingRecipeSerializer<StatueRecipes.Clearing>>
            STATUE_CLEARING = RECIPE_SERIALIZERS.register("statue_clearing",
                    () -> new SimpleCraftingRecipeSerializer<>(StatueRecipes.Clearing::new));

    // The same numbers as Create's own stationary contraptions.
    public static final DeferredHolder<EntityType<?>, EntityType<SailContraptionEntity>> SAIL_ENTITY =
            ENTITIES.register("sail", () -> EntityType.Builder.<SailContraptionEntity>of(SailContraptionEntity::new, MobCategory.MISC)
                    .setTrackingRange(20).setUpdateInterval(40).setShouldReceiveVelocityUpdates(false)
                    .fireImmune().sized(1, 1).build("sail"));
    public static final DeferredHolder<ContraptionType, ContraptionType> SAIL_CONTRAPTION =
            CONTRAPTIONS.register("sail", () -> new ContraptionType(SailContraption::new));

    /** Lists the sails' push under its own name in Simulated's contraption diagram. */
    public static final DeferredHolder<ForceGroup, ForceGroup> WIND_FORCE = FORCE_GROUPS.register("wind",
            () -> new ForceGroup(Component.translatable("force_group.sable_sailing.wind"),
                    Component.translatable("force_group.sable_sailing.wind.description"), 0xBFE3EA, true));
    /** The same for the lift of the air inside a hull. */
    public static final DeferredHolder<ForceGroup, ForceGroup> AIR_POCKET_FORCE = FORCE_GROUPS.register("air_pockets",
            () -> new ForceGroup(Component.translatable("force_group.sable_sailing.air_pockets"),
                    Component.translatable("force_group.sable_sailing.air_pockets.description"), 0x3F9BD8, true));
    /** The same for the water's resistance to slipping sideways. */
    public static final DeferredHolder<ForceGroup, ForceGroup> LATERAL_DRAG_FORCE = FORCE_GROUPS.register("lateral_drag",
            () -> new ForceGroup(Component.translatable("force_group.sable_sailing.lateral_drag"),
                    Component.translatable("force_group.sable_sailing.lateral_drag.description"), 0x2B4C9B, true));

    /**
     * How long the line of a bobber cast from a ship is, in blocks, once it has landed. Bobbers without one are fished
     * as ever. Not saved, as bobbers aren't, and sent to clients by {@link com.lincstoel.sablesailing.fishing.TrollingLine}.
     */
    public static final DeferredHolder<AttachmentType<?>, AttachmentType<Float>> LINE_LENGTH =
            ATTACHMENTS.register("line_length", () -> AttachmentType.builder(() -> 0f).build());

    static {
        ITEMS.registerSimpleBlockItem(HALYARD_WINCH);
        ITEMS.registerSimpleBlockItem(FLAGPOLE);
        ITEMS.registerSimpleBlockItem(BILGE_PUMP);
        ITEMS.registerItem("statue", properties -> new StatueItem(STATUE.get(), properties));
        TABS.register("main", () -> CreativeModeTab.builder()
                .title(Component.translatable("itemGroup.sable_sailing"))
                .icon(() -> HALYARD_WINCH.toStack())
                .displayItems((parameters, output) -> {
                    output.accept(HALYARD_WINCH);
                    output.accept(FLAGPOLE);
                    output.accept(BILGE_PUMP);
                    output.accept(STATUE);
                }).build());
    }

    static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        BLOCK_ENTITIES.register(modBus);
        COMPONENTS.register(modBus);
        RECIPE_SERIALIZERS.register(modBus);
        ENTITIES.register(modBus);
        TABS.register(modBus);
        CONTRAPTIONS.register(modBus);
        FORCE_GROUPS.register(modBus);
        ATTACHMENTS.register(modBus);
        modBus.addListener(SailingRegistry::commonSetup);
        modBus.addListener(SailingRegistry::registerCapabilities);
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlockEntity(Capabilities.FluidHandler.BLOCK, BILGE_PUMP_BE.get(),
                (pump, side) -> side == Direction.UP ? pump.water() : null);
    }

    private static void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(() -> {
            BlockStressValues.IMPACTS.register(HALYARD_WINCH.get(), () -> 4.0);
            BlockStressValues.IMPACTS.register(BILGE_PUMP.get(), () -> 4.0);
            BlockMovementChecks.registerAttachedCheck(FurledSailBlock::isAttachedTowards);
        });
    }

    private SailingRegistry() {
    }
}
