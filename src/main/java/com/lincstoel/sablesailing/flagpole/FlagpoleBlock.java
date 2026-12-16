package com.lincstoel.sablesailing.flagpole;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BannerItem;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** One length of a flagpole. Each can fly a banner, which points where the wind blows. */
public class FlagpoleBlock extends BaseEntityBlock {
    public static final MapCodec<FlagpoleBlock> CODEC = simpleCodec(FlagpoleBlock::new);
    /** Whether this is the top of the pole, which has a knob on it. */
    public static final BooleanProperty TOP = BooleanProperty.create("top");
    private static final VoxelShape SHAPE = box(6, 0, 6, 10, 16, 10);

    public FlagpoleBlock(Properties properties) {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(TOP, true));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(TOP);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(TOP, !context.getLevel().getBlockState(context.getClickedPos().above()).is(this));
    }

    @Override
    protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor, LevelAccessor level,
            BlockPos pos, BlockPos neighborPos) {
        return direction == Direction.UP ? state.setValue(TOP, !neighbor.is(this)) : state;
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
            Player player, InteractionHand hand, BlockHitResult hit) {
        if (stack.getItem() instanceof BannerItem && level.getBlockEntity(pos) instanceof FlagpoleBlockEntity pole) {
            if (!player.mayBuild()) {
                return ItemInteractionResult.FAIL;
            }
            if (!level.isClientSide) {
                ItemStack old = pole.getBanner();
                pole.setBanner(stack.consumeAndReturn(1, player));
                give(player, old);
                level.playSound(null, pos, SoundEvents.WOOL_PLACE, SoundSource.BLOCKS, 1f, 1f);
                level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
            }
            return ItemInteractionResult.sidedSuccess(level.isClientSide);
        }
        if (stack.is(asItem()) && !player.isShiftKeyDown() && player.mayBuild()) {
            return extend(stack, level, pos, player);
        }
        return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
    }

    /** Adds a length to the top of the pole, so it can be raised from the deck. */
    private ItemInteractionResult extend(ItemStack stack, Level level, BlockPos pos, Player player) {
        BlockPos.MutableBlockPos top = pos.mutable();
        while (level.getBlockState(top).is(this)) {
            top.move(Direction.UP);
        }
        if (level.isOutsideBuildHeight(top) || !level.getBlockState(top).canBeReplaced()
                || !level.isUnobstructed(defaultBlockState(), top, CollisionContext.of(player))
                || !level.mayInteract(player, top) || !(stack.getItem() instanceof BlockItem)) {
            // Failing would let the item go on to place a pole beside this one instead.
            return ItemInteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            level.setBlockAndUpdate(top, defaultBlockState());
            SoundType sound = defaultBlockState().getSoundType(level, top, player);
            level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2,
                    sound.getPitch() * 0.8f);
            level.gameEvent(player, GameEvent.BLOCK_PLACE, top);
            stack.consume(1, player);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    /** An empty hand takes the banner down. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (!player.getMainHandItem().isEmpty() || !player.mayBuild()
                || !(level.getBlockEntity(pos) instanceof FlagpoleBlockEntity pole) || pole.getBanner().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            ItemStack banner = pole.getBanner();
            pole.setBanner(ItemStack.EMPTY);
            give(player, banner);
            level.playSound(null, pos, SoundEvents.WOOL_BREAK, SoundSource.BLOCKS, 1f, 1f);
            level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void give(Player player, ItemStack banner) {
        if (!banner.isEmpty()) {
            player.getInventory().placeItemBackInInventory(banner);
        }
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !movedByPiston
                && level.getBlockEntity(pos) instanceof FlagpoleBlockEntity pole) {
            popResource(level, pos, pole.getBanner());
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new FlagpoleBlockEntity(pos, state);
    }
}
