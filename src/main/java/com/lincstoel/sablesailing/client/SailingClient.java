package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.lincstoel.sablesailing.client.iris.PackWater;
import com.lincstoel.sablesailing.client.ponder.SailingPonderPlugin;
import com.lincstoel.sablesailing.wind.ClientWind;
import com.simibubi.create.content.contraptions.render.ContraptionEntityRenderer;
import com.simibubi.create.content.contraptions.render.ContraptionVisual;
import dev.engine_room.flywheel.lib.visualization.SimpleEntityVisualizer;
import net.createmod.ponder.foundation.PonderIndex;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.extensions.common.RegisterClientExtensionsEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;
import net.neoforged.neoforge.common.NeoForge;

@Mod(value = SableSailing.MOD_ID, dist = Dist.CLIENT)
public final class SailingClient {
    public SailingClient(IEventBus modBus, ModContainer container) {
        HalyardWinchRenderer.loadModels();
        PonderIndex.addPlugin(new SailingPonderPlugin());
        modBus.addListener(SailingClient::registerRenderers);
        modBus.addListener(SailingClient::clientSetup);
        modBus.addListener(ClientSavedPoses::registerKeys);
        modBus.addListener((RegisterClientExtensionsEvent event) ->
                event.registerItem(StatueItemRenderer.EXTENSIONS, SailingRegistry.STATUE.get().asItem()));
        modBus.addListener((RegisterClientReloadListenersEvent event) ->
                event.registerReloadListener(StatueItemRenderer.EXTENSIONS.getCustomRenderer()));
        modBus.addListener((ModelEvent.RegisterGeometryLoaders event) ->
                event.register(SableSailing.rl("sail_cloth"), new SailClothModel.Loader()));
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> ClientWind.tick());
        if (BilgePumpRenderer.IRIS) {
            NeoForge.EVENT_BUS.addListener(PackWater::onRenderStage);
        }
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
    }

    private static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(SailingRegistry.SAIL_ENTITY.get(), ContraptionEntityRenderer::new);
        event.registerBlockEntityRenderer(SailingRegistry.HALYARD_WINCH_BE.get(), HalyardWinchRenderer::new);
        event.registerBlockEntityRenderer(SailingRegistry.FLAGPOLE_BE.get(), FlagpoleRenderer::new);
        event.registerBlockEntityRenderer(SailingRegistry.BILGE_PUMP_BE.get(), BilgePumpRenderer::new);
        event.registerBlockEntityRenderer(SailingRegistry.STATUE_BE.get(), StatueRenderer::new);
    }

    private static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(() -> SimpleEntityVisualizer.builder(SailingRegistry.SAIL_ENTITY.get())
                .factory(ContraptionVisual::new)
                .neverSkipVanillaRender()
                .apply());
    }
}
