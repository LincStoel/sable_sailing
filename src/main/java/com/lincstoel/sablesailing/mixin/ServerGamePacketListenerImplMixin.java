package com.lincstoel.sablesailing.mixin;

import com.lincstoel.sablesailing.hull.HullWater;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Keeps servers from kicking players for flying when they are swimming in the hull of a ship that isn't in the sea. */
@Mixin(ServerGamePacketListenerImpl.class)
abstract class ServerGamePacketListenerImplMixin {
    @ModifyReturnValue(method = "noBlocksAround", at = @At("RETURN"))
    private boolean sableSailing$noticeHullWater(boolean nothingAround, Entity entity) {
        return nothingAround && HullWater.around(entity) == null;
    }
}
