package com.lincstoel.sablesailing;

import com.lincstoel.sablesailing.fishing.TrollingLine;
import com.lincstoel.sablesailing.fishing.TrollingLinePayload;
import com.lincstoel.sablesailing.statue.FigurePosePayload;
import com.lincstoel.sablesailing.statue.SavedPosePayloads;
import com.lincstoel.sablesailing.statue.SavedPoses;
import com.lincstoel.sablesailing.statue.StatueRecipes;
import com.lincstoel.sablesailing.hull.LateralDrag;
import com.lincstoel.sablesailing.hull.ShipHull;
import com.lincstoel.sablesailing.wind.WindCommand;
import com.lincstoel.sablesailing.wind.WindPayload;
import com.lincstoel.sablesailing.wind.Wind;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.neoforge.common.NeoForge;
import org.slf4j.Logger;

@Mod(SableSailing.MOD_ID)
public final class SableSailing {
    public static final String MOD_ID = "sable_sailing";
    public static final Logger LOGGER = LogUtils.getLogger();

    public SableSailing(IEventBus modBus, ModContainer container) {
        SailingRegistry.register(modBus);
        modBus.addListener(WindPayload::register);
        modBus.addListener(FigurePosePayload::register);
        modBus.addListener(SavedPosePayloads::register);
        modBus.addListener(TrollingLinePayload::register);
        NeoForge.EVENT_BUS.addListener(Wind::onServerTick);
        NeoForge.EVENT_BUS.addListener(Wind::onPlayerJoin);
        NeoForge.EVENT_BUS.addListener(WindCommand::register);
        NeoForge.EVENT_BUS.addListener(ShipHull::onLevelTick);
        NeoForge.EVENT_BUS.addListener(ShipHull::onServerStopped);
        NeoForge.EVENT_BUS.addListener(LateralDrag::onPhysicsTick);
        NeoForge.EVENT_BUS.addListener(LateralDrag::onLevelTick);
        NeoForge.EVENT_BUS.addListener(LateralDrag::onServerStopped);
        NeoForge.EVENT_BUS.addListener(StatueRecipes::onGrindstonePlace);
        NeoForge.EVENT_BUS.addListener(SavedPoses::onServerStopped);
        NeoForge.EVENT_BUS.addListener(TrollingLine::onStartTracking);
        container.registerConfig(ModConfig.Type.SERVER, SailingConfig.SPEC);
        container.registerConfig(ModConfig.Type.CLIENT, SailingConfig.CLIENT_SPEC);
    }

    public static ResourceLocation rl(String path) {
        return ResourceLocation.fromNamespaceAndPath(MOD_ID, path);
    }
}
