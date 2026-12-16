package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.kinetics.base.HorizontalAxisKineticBlock;
import com.simibubi.create.foundation.block.IBE;
import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Has the ship it is on hold air inside its hull, and while it is turned, pumps out any water that gets in. */
public class BilgePumpBlock extends HorizontalAxisKineticBlock implements IBE<BilgePumpBlockEntity>,
        BlockSubLevelAssemblyListener {
    private static final VoxelShape SHAPE = Shapes.or(Block.box(0, 0, 0, 16, 3, 16), Block.box(2, 3, 2, 14, 13, 14),
            Block.box(5, 13, 5, 11, 16, 11));

    public BilgePumpBlock(Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }

    /** Says how the ship's hull is doing, for players without goggles. The game also asks this about items it has no use for. */
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit) {
        if (player.isShiftKeyDown() || !player.getMainHandItem().isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            withBlockEntityDo(level, pos, pump -> player.displayClientMessage(
                    ComponentUtils.formatList(pump.report(), CommonComponents.SPACE), true));
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void afterMove(ServerLevel from, ServerLevel to, BlockState state, BlockPos oldPos, BlockPos newPos) {
        withBlockEntityDo(to, newPos, BilgePumpBlockEntity::onMovedWithBlocks);
    }

    @Override
    public Class<BilgePumpBlockEntity> getBlockEntityClass() {
        return BilgePumpBlockEntity.class;
    }

    @Override
    public BlockEntityType<? extends BilgePumpBlockEntity> getBlockEntityType() {
        return SailingRegistry.BILGE_PUMP_BE.get();
    }
}
