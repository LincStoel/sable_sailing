package com.lincstoel.sablesailing.mixin.starcatcher;

import com.lincstoel.sablesailing.fishing.TrollingLine;
import com.wdiscute.starcatcher.bobentity.FishingBobEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tows a Starcatcher rod's bobber behind the ship it was cast from, as a fishing rod's: see {@link TrollingLine}. */
@Mixin(FishingBobEntity.class)
abstract class FishingBobEntityMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void sableSailing$troll(CallbackInfo info) {
        FishingBobEntity self = (FishingBobEntity) (Object) this;
        TrollingLine.tick(self, self.player, self.hookedIn != null);
    }
}
