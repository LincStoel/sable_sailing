package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.GameEvent;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;

/** A pose set in the posing screen, sent for the server to check and keep. */
public record FigurePosePayload(BlockPos pos, FigurePose pose) implements CustomPacketPayload {
    public static final Type<FigurePosePayload> TYPE = new Type<>(SableSailing.rl("figure_pose"));
    private static final StreamCodec<ByteBuf, FigurePosePayload> CODEC = StreamCodec.composite(
            BlockPos.STREAM_CODEC, FigurePosePayload::pos, FigurePose.STREAM_CODEC, FigurePosePayload::pose,
            FigurePosePayload::new);

    public static void register(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(TYPE, CODEC, FigurePosePayload::handle);
    }

    private static void handle(FigurePosePayload payload, IPayloadContext context) {
        apply(context.player(), payload.pos, payload.pose);
    }

    /** Poses the statue at {@code pos} for a player, if they may and the pose stands on the platform. */
    public static boolean apply(Player player, BlockPos pos, FigurePose pose) {
        Level level = player.level();
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof StatueBlockEntity statue)
                || !player.mayBuild() || !level.mayInteract(player, pos) || !player.canInteractWithBlock(pos, 4)) {
            return false;
        }
        // The screen won't send a pose that floats, but nothing stops another client from doing so.
        if (pose.model() != statue.model() || !pose.isFinite() || !FigureRig.solve(pose).touchesBase()) {
            return false;
        }
        statue.setPose(pose);
        level.gameEvent(player, GameEvent.BLOCK_CHANGE, pos);
        return true;
    }

    @Override
    public Type<FigurePosePayload> type() {
        return TYPE;
    }
}
