package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.hull.LateralDrag;
import com.lincstoel.sablesailing.hull.ShipHull;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Notices every change to a ship's hull. NeoForge's own events miss doors, explosions and much else. */
@Mixin(LevelChunk.class)
abstract class LevelChunkMixin {
    @Shadow
    @Final
    Level level;

    @Inject(method = "setBlockState", at = @At("RETURN"))
    private void sableSailing$onBlockChanged(BlockPos pos, BlockState state, boolean isMoving,
            CallbackInfoReturnable<BlockState> result) {
        // Null if the block was already the same.
        if (result.getReturnValue() != null) {
            ShipHull.onBlockChanged(level, pos, result.getReturnValue(), state);
            LateralDrag.onBlockChanged(level, pos, result.getReturnValue(), state);
        }
    }
}
