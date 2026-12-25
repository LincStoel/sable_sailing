package com.lincstoel.sablesailing.client.ponder;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.infrastructure.ponder.AllCreatePonderTags;
import net.createmod.ponder.api.registration.PonderPlugin;
import net.createmod.ponder.api.registration.PonderSceneRegistrationHelper;
import net.createmod.ponder.api.registration.PonderTagRegistrationHelper;
import net.createmod.ponder.api.registration.SharedTextRegistrationHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.registries.DeferredHolder;

/** The mod's Ponder scenes, which Create shows when a player holds the Ponder key over one of its blocks. */
public final class SailingPonderPlugin implements PonderPlugin {
    /** The mod's own tag in the Ponder index. */
    public static final ResourceLocation SAILING = SableSailing.rl("sailing");

    @Override
    public String getModId() {
        return SableSailing.MOD_ID;
    }

    @Override
    public void registerScenes(PonderSceneRegistrationHelper<ResourceLocation> registry) {
        PonderSceneRegistrationHelper<DeferredHolder<?, ?>> helper = registry.withKeyFunction(DeferredHolder::getId);
        helper.forComponents(SailingRegistry.HALYARD_WINCH)
                .addStoryBoard(SailScenes.SCHEMATIC, SailScenes::rigging, SAILING)
                .addStoryBoard(SailScenes.SCHEMATIC, SailScenes::reefing)
                .addStoryBoard(SailScenes.SCHEMATIC, SailScenes::stowing)
                .addStoryBoard(SailScenes.SCHEMATIC, SailScenes::flagpole);
        helper.forComponents(SailingRegistry.FLAGPOLE)
                .addStoryBoard(SailScenes.SCHEMATIC, SailScenes::flagpole, SAILING);
        helper.forComponents(SailingRegistry.BILGE_PUMP)
                .addStoryBoard(PumpScenes.SCHEMATIC, PumpScenes::hull, SAILING)
                .addStoryBoard(PumpScenes.SCHEMATIC, PumpScenes::flooding);
        helper.forComponents(SailingRegistry.STATUE)
                .addStoryBoard(StatuePonderScenes.GALLERY, StatuePonderScenes::posing, AllCreatePonderTags.DECORATION)
                .addStoryBoard(StatuePonderScenes.DRESSING, StatuePonderScenes::dressing);
    }

    @Override
    public void registerTags(PonderTagRegistrationHelper<ResourceLocation> registry) {
        registry.registerTag(SAILING)
                .addToIndex()
                .item(SailingRegistry.HALYARD_WINCH.get())
                .title("Sable Sailing")
                .description("Blocks for rigging and sailing ships")
                .register();
        PonderTagRegistrationHelper<DeferredHolder<?, ?>> helper = registry.withKeyFunction(DeferredHolder::getId);
        helper.addToTag(SAILING)
                .add(SailingRegistry.HALYARD_WINCH)
                .add(SailingRegistry.FLAGPOLE)
                .add(SailingRegistry.BILGE_PUMP);
        // Statues are as much for a garden as for a ship.
        helper.addToTag(AllCreatePonderTags.DECORATION)
                .add(SailingRegistry.STATUE);
    }

    @Override
    public void registerSharedText(SharedTextRegistrationHelper helper) {
        SailScenes.SHARED_TEXT.forEach(helper::registerSharedText);
    }
}
