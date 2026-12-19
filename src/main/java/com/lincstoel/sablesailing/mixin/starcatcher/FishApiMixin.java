package com.lincstoel.sablesailing.mixin.starcatcher;

import com.lincstoel.sablesailing.fishing.TrollingLine;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.wdiscute.starcatcher.fish.FishApi;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Lands what Starcatcher throws to an angler on a ship on its deck, be it the fish or a mob that came with it. */
@Mixin(FishApi.class)
abstract class FishApiMixin {
    @WrapOperation(method = "finishFishing", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/server/level/ServerLevel;addFreshEntity(Lnet/minecraft/world/entity/Entity;)Z"))
    private static boolean sableSailing$throwToDeck(ServerLevel level, Entity thrown, Operation<Boolean> original,
            @Local(argsOnly = true) ServerPlayer angler) {
        TrollingLine.throwToDeck(thrown, angler);
        return original.call(level, thrown);
    }
}
