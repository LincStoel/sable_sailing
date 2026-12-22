package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.SableSailing;
import java.lang.reflect.Field;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Plays the game by itself to see what the GameTests can't: how things are drawn, and how screens behave under the
 * mouse. Run by {@code ./gradlew runClientHarness}, which turns it on with the {@code sable_sailing.harness} system
 * property; other runs load it too but leave it off. {@code -PharnessSuite} picks what it looks at (see {@link #SUITE}).
 * It makes a flat creative world, runs {@link StatueScenes} or {@link PonderHarness},
 * saves screenshots to {@code run-harness/screenshots} and results to {@code run-harness/harness/results.txt}, and
 * closes the game.
 */
@EventBusSubscriber(modid = SableSailing.MOD_ID, value = Dist.CLIENT)
final class ClientHarness {
    static final boolean ENABLED = Boolean.getBoolean("sable_sailing.harness");
    /** What to look at: {@code statue} (the default), or what {@link PonderHarness} does. */
    private static final String SUITE = System.getProperty("sable_sailing.harness.suite", "statue");
    /** Closes the game regardless if the harness hasn't finished by then, as something has got stuck. */
    private static final long GIVE_UP_MILLIS = 10 * 60 * 1000;
    static final String WORLD = "harness";

    private static HarnessScript script;

    @SubscribeEvent
    static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED) {
            return;
        }
        Minecraft minecraft = Minecraft.getInstance();
        if (script == null) {
            script = new HarnessScript();
            startWatchdog();
            script.waitUntil("reach the title screen",
                    () -> minecraft.getOverlay() == null && minecraft.screen instanceof TitleScreen, 20 * 60 * 5);
            script.then("create a flat world", ClientHarness::createWorld);
            script.waitUntil("join the world", () -> minecraft.level != null && minecraft.player != null
                    && minecraft.screen == null && minecraft.getSingleplayerServer() != null, 20 * 60 * 3);
            switch (SUITE) {
                case "ponder-schematics" -> PonderHarness.addSchematics(script);
                case "ponder" -> PonderHarness.addScenes(script);
                default -> StatueScenes.add(script);
            }
            // Gives the last screenshots time to be written.
            script.waitTicks(40);
        }
        // Leave the player's own mouse free, rather than captured by the game whenever no screen is open.
        if (minecraft.mouseHandler.isMouseGrabbed()) {
            minecraft.mouseHandler.releaseMouse();
        }
        script.tick();
    }

    private static void createWorld() {
        Minecraft minecraft = Minecraft.getInstance();
        GameRules rules = new GameRules();
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        LevelSettings settings = new LevelSettings(WORLD, GameType.CREATIVE, false, Difficulty.PEACEFUL, true, rules,
                WorldDataConfiguration.DEFAULT);
        minecraft.createWorldOpenFlows().createFreshLevel(WORLD, settings, new WorldOptions(1, false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static void startWatchdog() {
        Thread watchdog = new Thread(() -> {
            try {
                Thread.sleep(GIVE_UP_MILLIS);
            } catch (InterruptedException e) {
                return;
            }
            List<String> results = new java.util.ArrayList<>(script.results());
            results.add("FAIL the harness gave up after " + GIVE_UP_MILLIS / 60000 + " minutes");
            HarnessScript.write(results);
            Runtime.getRuntime().halt(2);
        }, "Client harness watchdog");
        watchdog.setDaemon(true);
        watchdog.start();
    }

    /**
     * Puts the mouse at a point on a screen, in the screen's own coordinates, for what is drawn under it, such as
     * tooltips. Clicks and drags are given to screens directly instead.
     */
    static void moveMouse(double x, double y) {
        Minecraft minecraft = Minecraft.getInstance();
        var window = minecraft.getWindow();
        try {
            Field xpos = minecraft.mouseHandler.getClass().getDeclaredField("xpos");
            Field ypos = minecraft.mouseHandler.getClass().getDeclaredField("ypos");
            xpos.setAccessible(true);
            ypos.setAccessible(true);
            xpos.setDouble(minecraft.mouseHandler, x * window.getScreenWidth() / window.getGuiScaledWidth());
            ypos.setDouble(minecraft.mouseHandler, y * window.getScreenHeight() / window.getGuiScaledHeight());
        } catch (ReflectiveOperationException error) {
            throw new IllegalStateException(error);
        }
    }

    private ClientHarness() {
    }
}
