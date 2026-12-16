package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SableSailing;
import net.minecraft.gametest.framework.GameTestServer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Keeps the tests close to the middle of the world. The GameTest server picks a random place up to 15 million blocks
 * out, where Sable's positions are too coarse for ships to move or be joined together properly.
 */
@EventBusSubscriber(modid = SableSailing.MOD_ID)
final class TestsNearOrigin {
    /** The place is the first thing the server draws from the world's random numbers; this seed makes it x 4, z 53. */
    private static final long SEED = 123076501804896L;

    @SubscribeEvent
    static void beforeTestsStart(ServerTickEvent.Post event) {
        if (event.getServer() instanceof GameTestServer && event.getServer().getTickCount() <= 1) {
            event.getServer().overworld().random.setSeed(SEED);
        }
    }

    private TestsNearOrigin() {
    }
}
