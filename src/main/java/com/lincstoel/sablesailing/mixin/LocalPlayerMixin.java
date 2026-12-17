package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.hull.HullWater;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lets players sprint under water in a flooded hull, which is how they start to swim. */
@Mixin(LocalPlayer.class)
abstract class LocalPlayerMixin {
    @ModifyExpressionValue(method = "aiStep", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/player/LocalPlayer;canStartSwimming()Z"))
    private boolean sableSailing$startSwimmingInHull(boolean canStart) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        return canStart || self.isUnderWater() && HullWater.around(self) != null;
    }
}
