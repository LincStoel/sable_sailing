package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.client.StatueScreen;
import com.lincstoel.sablesailing.statue.StatueBlockEntity.Part;
import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.content.equipment.wrench.WrenchItem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Equipable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * A posable figure on a platform, standing straight out from whatever face it was placed on: one block for a cat or a
 * wolf, two for most, three for an enderman. The block with the platform holds everything about the figure; the rest
 * only keep the space clear and pass clicks down.
 */
public class StatueBlock extends BaseEntityBlock implements IWrenchable {
    public static final MapCodec<StatueBlock> CODEC = simpleCodec(StatueBlock::new);
    /** The way the figure stands out, from the platform toward its head. */
    public static final DirectionProperty FACING = BlockStateProperties.FACING;
    /** How many blocks out from the platform's this one is. */
    public static final IntegerProperty SEGMENT = IntegerProperty.create("segment", 0, 2);
    /** Whether it is the last of the statue's blocks, with none beyond it. */
    public static final BooleanProperty TOP = BooleanProperty.create("top");

    public StatueBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(SEGMENT, 0)
                .setValue(TOP, false));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, SEGMENT, TOP);
    }

    private static boolean isBase(BlockState state) {
        return state.getValue(SEGMENT) == 0;
    }

    /** Where the block with the platform is, from any of the statue's blocks. */
    public static BlockPos basePos(BlockState state, BlockPos pos) {
        return pos.relative(state.getValue(FACING).getOpposite(), state.getValue(SEGMENT));
    }

    @Nullable
    private static StatueBlockEntity statue(BlockGetter level, BlockState state, BlockPos pos) {
        return level.getBlockEntity(basePos(state, pos)) instanceof StatueBlockEntity statue ? statue : null;
    }

    @Nullable
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getClickedFace();
        int segments = StatueItem.model(context.getItemInHand()).segments();
        Level level = context.getLevel();
        for (int i = 1; i < segments; i++) {
            BlockPos above = context.getClickedPos().relative(facing, i);
            if (level.isOutsideBuildHeight(above) || !level.getBlockState(above).canBeReplaced(context)) {
                return null;
            }
        }
        return defaultBlockState().setValue(FACING, facing).setValue(TOP, segments == 1);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
        Direction facing = state.getValue(FACING);
        int segments = StatueItem.model(stack).segments();
        for (int i = 1; i < segments; i++) {
            level.setBlock(pos.relative(facing, i), state.setValue(SEGMENT, i).setValue(TOP, i == segments - 1),
                    Block.UPDATE_ALL);
        }
        if (placer != null && level.getBlockEntity(pos) instanceof StatueBlockEntity statue) {
            FigurePose pose = statue.getPose().copy();
            Vec3 look = placer.getLookAngle();
            pose.setYaw(FigureRig.placedYaw(facing, new Vector3f((float) look.x, 0, (float) look.z)));
            statue.setPose(pose);
        }
    }

    /** Turned with whatever it stands in, as in a rotated paste or a bearing, so that its blocks still find each other. */
    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return state.rotate(mirror.getRotation(state.getValue(FACING)));
    }

    /** Every block of the statue goes when any does. */
    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        Direction facing = state.getValue(FACING);
        int segment = state.getValue(SEGMENT);
        int expected;
        if (direction == facing && !state.getValue(TOP)) {
            expected = segment + 1;
        } else if (direction == facing.getOpposite() && segment > 0) {
            expected = segment - 1;
        } else {
            return state;
        }
        boolean partner = neighbor.is(this) && neighbor.getValue(FACING) == facing
                && neighbor.getValue(SEGMENT) == expected && (expected > segment || !neighbor.getValue(TOP));
        return partner ? state : Blocks.AIR.defaultBlockState();
    }

    /** Breaking another of its blocks in creative would otherwise drop the statue from the platform's. */
    @Override
    public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide && player.isCreative() && !isBase(state)) {
            BlockPos base = basePos(state, pos);
            BlockState lower = level.getBlockState(base);
            if (lower.is(this) && isBase(lower)) {
                level.setBlock(base, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
                level.levelEvent(player, 2001, base, Block.getId(lower));
            }
        }
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !movedByPiston
                && level.getBlockEntity(pos) instanceof StatueBlockEntity statue) {
            statue.forEachContent(stack -> popResource(level, pos, stack));
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        StatueBlockEntity statue = statue(level, state, pos);
        int segment = state.getValue(SEGMENT);
        if (statue != null) {
            return statue.outline(segment);
        }
        return FigureShapes.standing(segment == 2 ? StatueModel.ENDERMAN : StatueModel.PLAYER, state.getValue(FACING),
                segment);
    }

    @Override
    protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return FigureShapes.platform(state.getValue(FACING), state.getValue(SEGMENT));
    }

    @Override
    protected boolean isPathfindable(BlockState state, PathComputationType type) {
        return false;
    }

    /** Drawn entirely by its renderer, but still breaks into particles. */
    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        StatueBlockEntity statue = statue(level, state, pos);
        if (stack.isEmpty() || statue == null) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        // Create's wrench takes off a copied block, through onWrenched.
        if (stack.getItem() instanceof WrenchItem) {
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        if (!player.mayBuild()) {
            return ItemInteractionResult.FAIL;
        }
        StatueModel model = statue.model();
        EquipmentSlot worn = wornSlot(stack);
        if (worn != null && model.wears(worn, stack)) {
            return equip(statue, worn, stack, player, level);
        }
        BlockState look = copyableLook(stack, level, pos);
        if (look != null) {
            Part part = StatueBlockEntity.onPlatform(statue.toPlatform(hit.getLocation())) ? Part.PLATFORM
                    : Part.FIGURE;
            return copyLook(statue, part, look, stack, player, level);
        }
        EquipmentSlot heldIn = statue.rig().nearestSlot(statue.toModel(hit.getLocation()), model::holds);
        if (heldIn == null) {
            // Nothing it can wear or hold, as for a creeper or a cat: the item is used as it would be anywhere.
            return ItemInteractionResult.SKIP_DEFAULT_BLOCK_INTERACTION;
        }
        return equip(statue, heldIn, stack, player, level);
    }

    /** An empty hand opens the posing screen, or takes off what is worn nearest the click when sneaking. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        StatueBlockEntity statue = statue(level, state, pos);
        if (statue == null || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (player.isSecondaryUseActive()) {
            EquipmentSlot slot = statue.rig().nearestSlot(statue.toModel(hit.getLocation()), statue::hasItem);
            if (slot == null) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                ItemStack taken = statue.getItem(slot);
                statue.setItem(slot, ItemStack.EMPTY);
                player.getInventory().placeItemBackInInventory(taken);
                level.playSound(null, pos, SoundEvents.ARMOR_STAND_HIT, SoundSource.BLOCKS, 1f, 1f);
                level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (level.isClientSide) {
            StatueScreen.open(statue.getBlockPos());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /**
     * The armor slot something is worn in, including blocks worn on the head such as carved pumpkins and skulls, and
     * the body for animal armor.
     */
    @Nullable
    private static EquipmentSlot wornSlot(ItemStack stack) {
        EquipmentSlot slot = stack.getEquipmentSlot();
        if (slot == null) {
            Equipable equipable = Equipable.get(stack);
            slot = equipable == null ? null : equipable.getEquipmentSlot();
        }
        return slot != null && slot.isArmor() ? slot : null;
    }

    /**
     * The block whose look an item would give a part: any whole, plain block, as with Create's copycats. Blocks with
     * block entities are left out, as their look often comes from them.
     */
    @Nullable
    static BlockState copyableLook(ItemStack stack, BlockGetter level, BlockPos pos) {
        if (!(stack.getItem() instanceof BlockItem item)) {
            return null;
        }
        Block block = item.getBlock();
        BlockState look = block.defaultBlockState();
        if (block instanceof EntityBlock || block instanceof StatueBlock
                || look.getRenderShape() != RenderShape.MODEL || !look.isCollisionShapeFullBlock(level, pos)) {
            return null;
        }
        return look;
    }

    private static ItemInteractionResult equip(StatueBlockEntity statue, EquipmentSlot slot, ItemStack stack,
            Player player, Level level) {
        if (!level.isClientSide) {
            ItemStack old = statue.getItem(slot);
            statue.setItem(slot, stack.consumeAndReturn(1, player));
            give(player, old);
            level.playSound(null, statue.getBlockPos(), SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.BLOCKS,
                    1f, 1f);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, statue.getBlockPos());
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static ItemInteractionResult copyLook(StatueBlockEntity statue, Part part, BlockState look,
            ItemStack stack, Player player, Level level) {
        if (statue.look(part) == look) {
            // Nothing to change; consumed so that the block isn't placed beside the statue instead.
            return ItemInteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            BlockState old = statue.copiedLook(part);
            stack.consume(1, player);
            statue.setLook(part, look);
            if (old != null) {
                give(player, new ItemStack(old.getBlock()));
            }
            SoundType sound = look.getSoundType();
            level.playSound(null, statue.getBlockPos(), sound.getPlaceSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, statue.getBlockPos());
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void give(Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getAbilities().instabuild) {
            player.getInventory().placeItemBackInInventory(stack);
        }
    }

    /** Create's wrench takes the copied block off the part clicked, as it does from a copycat. */
    @Override
    public InteractionResult onWrenched(BlockState state, UseOnContext context) {
        Level level = context.getLevel();
        StatueBlockEntity statue = statue(level, state, context.getClickedPos());
        if (statue == null) {
            return InteractionResult.PASS;
        }
        Part part = StatueBlockEntity.onPlatform(statue.toPlatform(context.getClickLocation())) ? Part.PLATFORM
                : Part.FIGURE;
        BlockState old = statue.copiedLook(part);
        if (old == null) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            statue.setLook(part, null);
            if (context.getPlayer() != null) {
                give(context.getPlayer(), new ItemStack(old.getBlock()));
            }
            IWrenchable.playRemoveSound(level, statue.getBlockPos());
        }
        return InteractionResult.SUCCESS;
    }

    /** Picks up the whole statue, from any of its blocks. */
    @Override
    public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
        if (isBase(state) || context.getPlayer() == null) {
            return IWrenchable.super.onSneakWrenched(state, context);
        }
        BlockPos base = basePos(state, context.getClickedPos());
        BlockState lower = context.getLevel().getBlockState(base);
        if (!lower.is(this)) {
            return InteractionResult.PASS;
        }
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), base,
                context.isInside());
        return IWrenchable.super.onSneakWrenched(lower, new UseOnContext(context.getPlayer(), context.getHand(), hit));
    }

    /** Only the platform's block keeps the figure. */
    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return isBase(state) ? new StatueBlockEntity(pos, state) : null;
    }
}
