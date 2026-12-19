package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.fishing.TrollingLine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tows a fishing rod's bobber behind the ship it was cast from: see {@link TrollingLine}. */
@Mixin(FishingHook.class)
abstract class FishingHookMixin {
    @Inject(method = "tick", at = @At("RETURN"))
    private void sableSailing$troll(CallbackInfo info) {
        FishingHook self = (FishingHook) (Object) this;
        TrollingLine.tick(self, self.getPlayerOwner(), self.getHookedIn() != null);
    }

    /** The catch, not the experience, which appears at the angler's feet. */
    @WrapOperation(method = "retrieve", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/Level;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean sableSailing$throwToDeck(Level level, Entity thrown, Operation<Boolean> original) {
        Player angler = ((FishingHook) (Object) this).getPlayerOwner();
        if (thrown instanceof ItemEntity && angler != null) {
            TrollingLine.throwToDeck(thrown, angler);
        }
        return original.call(level, thrown);
    }
}
