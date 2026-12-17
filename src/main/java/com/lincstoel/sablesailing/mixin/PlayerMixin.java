package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.hull.HullWater;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Swimmers can only look up to go up if there is water above them, which the game looks for among the world's blocks. */
@Mixin(Player.class)
abstract class PlayerMixin {
    @ModifyExpressionValue(method = "travel", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/block/state/BlockState;getFluidState()Lnet/minecraft/world/level/material/FluidState;"))
    private FluidState sableSailing$swimUpInHull(FluidState above) {
        Player self = (Player) (Object) this;
        return above.isEmpty() && HullWater.at(self.level(), self.position().add(0, 0.9, 0)) != null
                ? Fluids.WATER.defaultFluidState() : above;
    }
}
