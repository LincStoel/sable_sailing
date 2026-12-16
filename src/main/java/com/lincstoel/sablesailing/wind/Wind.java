package com.lincstoel.sablesailing.wind;

import com.lincstoel.sablesailing.SailingConfig;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Vector3d;

/**
 * The one wind that blows over the whole world. It holds steady for some minutes, then swings round to a new direction
 * and strength, and rain and thunder make it stronger.
 */
public final class Wind extends SavedData {
    private static final String ID = "sable_sailing_wind";
    private static final Factory<Wind> FACTORY = new Factory<>(Wind::new, Wind::load);
    /** The most the wind turns in a tick, in degrees: a half turn takes a minute and a half. */
    private static final float TURN_PER_TICK = 0.1f;
    private static final float SPEED_PER_TICK = 0.01f;
    private static final int SYNC_TICKS = 20;

    /** Where the wind blows towards, in degrees like a player's: 0 is south, 90 west. */
    private float heading;
    private float speed;
    private float targetHeading;
    private float targetSpeed;
    private int ticksToShift;
    /** Set by command, and left alone by shifts and weather until released. */
    private boolean held;

    private Wind() {
        RandomSource random = RandomSource.create();
        heading = targetHeading = random.nextFloat() * 360;
        speed = targetSpeed = 8;
    }

    public static Wind of(MinecraftServer server) {
        return server.overworld().getDataStorage().computeIfAbsent(FACTORY, ID);
    }

    /** How fast the air moves, in blocks per second along each of the world's axes. */
    public static Vector3d velocity(ServerLevel level) {
        Wind wind = of(level.getServer());
        return velocity(wind.heading, wind.speed);
    }

    public static Vector3d velocity(float heading, float speed) {
        float radians = heading * Mth.DEG_TO_RAD;
        return new Vector3d(-Mth.sin(radians) * speed, 0, Mth.cos(radians) * speed);
    }

    public float heading() {
        return heading;
    }

    public float speed() {
        return speed;
    }

    /** Fixes the wind where it is told to until {@link #release}. */
    public void hold(MinecraftServer server, float heading, float speed) {
        held = true;
        this.heading = targetHeading = Mth.positiveModulo(heading, 360);
        this.speed = targetSpeed = speed;
        setDirty();
        sync(server);
    }

    public void release() {
        held = false;
        ticksToShift = 0;
        setDirty();
    }

    public static void onServerTick(ServerTickEvent.Post event) {
        MinecraftServer server = event.getServer();
        if (server.tickRateManager().runsNormally()) {
            of(server).tick(server);
        }
    }

    private void tick(MinecraftServer server) {
        if (!held) {
            ServerLevel overworld = server.overworld();
            if (--ticksToShift <= 0) {
                shift(overworld.getRandom());
            }
            float weather = 1 + 0.25f * overworld.getRainLevel(1) + 0.25f * overworld.getThunderLevel(1);
            heading = Mth.positiveModulo(Mth.approachDegrees(heading, targetHeading, TURN_PER_TICK), 360);
            speed = Mth.approach(speed, targetSpeed * weather, SPEED_PER_TICK);
            setDirty();
        }
        if (server.getTickCount() % SYNC_TICKS == 0) {
            sync(server);
        }
    }

    private void shift(RandomSource random) {
        targetHeading = Mth.positiveModulo(heading + (float) random.nextGaussian() * 60, 360);
        float min = SailingConfig.MIN_WIND.get().floatValue();
        float max = Math.max(min, SailingConfig.MAX_WIND.get().floatValue());
        // The sum of two rolls, so that middling winds are the most common.
        targetSpeed = Mth.lerp((random.nextFloat() + random.nextFloat()) / 2, min, max);
        ticksToShift = (int) (SailingConfig.SHIFT_MINUTES.get() * 1200 * (0.5 + random.nextFloat()));
    }

    private WindPayload payload() {
        return new WindPayload(heading, speed);
    }

    private void sync(MinecraftServer server) {
        PacketDistributor.sendToAllPlayers(payload());
    }

    public static void onPlayerJoin(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player, of(player.server).payload());
        }
    }

    @Override
    public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
        tag.putFloat("Heading", heading);
        tag.putFloat("Speed", speed);
        tag.putFloat("TargetHeading", targetHeading);
        tag.putFloat("TargetSpeed", targetSpeed);
        tag.putInt("TicksToShift", ticksToShift);
        tag.putBoolean("Held", held);
        return tag;
    }

    private static Wind load(CompoundTag tag, HolderLookup.Provider registries) {
        Wind wind = new Wind();
        wind.heading = tag.getFloat("Heading");
        wind.speed = tag.getFloat("Speed");
        wind.targetHeading = tag.getFloat("TargetHeading");
        wind.targetSpeed = tag.getFloat("TargetSpeed");
        wind.ticksToShift = tag.getInt("TicksToShift");
        wind.held = tag.getBoolean("Held");
        return wind;
    }
}
