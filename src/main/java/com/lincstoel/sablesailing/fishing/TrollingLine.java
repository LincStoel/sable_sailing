package com.lincstoel.sablesailing.fishing;

import com.lincstoel.sablesailing.SailingRegistry;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.jetbrains.annotations.Nullable;

/**
 * Tows a bobber cast from a ship behind it. Once the bobber lands while its angler is aboard, its line keeps the length
 * it had then for the rest of the cast, and pulls the bobber along as the ship sails on. If the bobber catches on
 * anything on the way, the ship's own blocks included, the line snaps.
 *
 * <p>Runs at the end of each bobber's tick on both sides. Only the server sets the line's length, and it tells clients,
 * which hold their own copy of the bobber to it: a vanilla client never takes the server's word for where a bobber is,
 * and Starcatcher's only every few ticks.
 */
public final class TrollingLine {
    /**
     * @param hooked whether the bobber is stuck in a mob or an item rather than floating, so that it follows that instead
     */
    public static void tick(Entity bobber, @Nullable Player angler, boolean hooked) {
        if (angler == null || hooked || bobber.isRemoved()) {
            return;
        }
        if (!bobber.hasData(SailingRegistry.LINE_LENGTH)) {
            if (!bobber.level().isClientSide && afloat(bobber) && aboard(angler)) {
                float length = (float) Math.max(FishingLine.SHORTEST, FishingLine.reach(angler.position(), bobber.position()));
                bobber.setData(SailingRegistry.LINE_LENGTH, length);
                PacketDistributor.sendToPlayersTrackingEntity(bobber, new TrollingLinePayload(bobber.getId(), length));
            }
            return;
        }
        float length = bobber.getData(SailingRegistry.LINE_LENGTH);
        Vec3 pull = FishingLine.pull(angler.position(), bobber.position(), length);
        if (pull.lengthSqr() == 0) {
            return;
        }
        // Moved rather than put there, so that it catches on whatever is in the way.
        bobber.move(MoverType.SELF, pull);
        bobber.setDeltaMovement(FishingLine.hold(bobber.getDeltaMovement(), angler.position(), bobber.position()));
        if (!bobber.level().isClientSide && FishingLine.snaps(angler.position(), bobber.position(), length)) {
            bobber.level().playSound(null, angler.getX(), angler.getY(), angler.getZ(), SoundEvents.LEASH_KNOT_BREAK,
                    SoundSource.PLAYERS, 1, 1.2f);
            bobber.kill();
        }
    }

    /**
     * Gives something a catch throws to its angler the speed of the ship they are on, so that it lands on deck rather
     * than in the wake.
     */
    public static void throwToDeck(Entity thrown, Player angler) {
        SubLevel ship = Sable.HELPER.getTrackingOrVehicleSubLevel(angler);
        if (ship == null) {
            return;
        }
        Vec3 onShip = ship.logicalPose().transformPositionInverse(angler.position());
        // In blocks per second.
        Vec3 velocity = Sable.HELPER.getVelocity(angler.level(), ship, onShip);
        thrown.setDeltaMovement(thrown.getDeltaMovement().add(velocity.scale(1 / 20.0)));
    }

    /** Tells a player who comes in sight of a bobber how long its line is. */
    public static void onStartTracking(PlayerEvent.StartTracking event) {
        Entity bobber = event.getTarget();
        if (bobber.hasData(SailingRegistry.LINE_LENGTH) && event.getEntity() instanceof ServerPlayer player) {
            PacketDistributor.sendToPlayer(player,
                    new TrollingLinePayload(bobber.getId(), bobber.getData(SailingRegistry.LINE_LENGTH)));
        }
    }

    private static boolean afloat(Entity bobber) {
        return !bobber.level().getFluidState(bobber.blockPosition()).isEmpty();
    }

    private static boolean aboard(Player angler) {
        return Sable.HELPER.getTrackingOrVehicleSubLevel(angler) != null;
    }

    private TrollingLine() {
    }
}
