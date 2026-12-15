package com.lincstoel.sablesailing;

import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod(SableSailing.MOD_ID)
public final class SableSailing {
    public static final String MOD_ID = "sable_sailing";
    public static final Logger LOGGER = LogUtils.getLogger();

    public SableSailing(IEventBus modBus, ModContainer container) {
    }

    public static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
