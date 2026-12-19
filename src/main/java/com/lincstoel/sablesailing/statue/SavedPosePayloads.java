package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.client.ClientSavedPoses;
import io.netty.buffer.ByteBuf;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;
import net.neoforged.neoforge.network.handling.IPayloadContext;
import net.neoforged.neoforge.network.registration.PayloadRegistrar;

/**
 * What the posing screen's Saved Poses drawer and the server say to each other. The screen asks for the poses saved
 * for its model, saves one under a name, or deletes one; the server answers each with the poses as they now are, and
 * a save also with how it went.
 */
public final class SavedPosePayloads {
    private static final StreamCodec<ByteBuf, StatueModel> MODEL = ByteBufCodecs.VAR_INT.map(
            ordinal -> StatueModel.values()[Math.floorMod(ordinal, StatueModel.values().length)], Enum::ordinal);
    private static final StreamCodec<ByteBuf, String> NAME = ByteBufCodecs.stringUtf8(SavedPose.MAX_NAME_LENGTH * 4);
    private static final StreamCodec<ByteBuf, String> TEXT = ByteBufCodecs.stringUtf8(256);
    /** More than any server should have, but a limit on what a client will read. */
    private static final int MAX_LISTED = 100_000;

    private SavedPosePayloads() {
    }

    public static void register(RegisterPayloadHandlersEvent event) {
        PayloadRegistrar registrar = event.registrar("1");
        registrar.playToServer(Request.TYPE, Request.CODEC, SavedPosePayloads::handleRequest);
        registrar.playToServer(Save.TYPE, Save.CODEC, SavedPosePayloads::handleSave);
        registrar.playToServer(Delete.TYPE, Delete.CODEC, SavedPosePayloads::handleDelete);
        registrar.playToServer(Undo.TYPE, Undo.CODEC, SavedPosePayloads::handleUndo);
        registrar.playToClient(Deleted.TYPE, Deleted.CODEC, (payload, context) -> ClientSavedPoses.receive(payload));
        registrar.playToClient(Listing.TYPE, Listing.CODEC, (payload, context) -> ClientSavedPoses.receive(payload));
        registrar.playToClient(Saved.TYPE, Saved.CODEC, (payload, context) -> ClientSavedPoses.receive(payload));
    }

    /** Asks for the poses saved for a model. */
    public record Request(StatueModel model) implements CustomPacketPayload {
        public static final Type<Request> TYPE = new Type<>(SableSailing.rl("saved_poses"));
        static final StreamCodec<ByteBuf, Request> CODEC = MODEL.map(Request::new, Request::model);

        @Override
        public Type<Request> type() {
            return TYPE;
        }
    }

    /** Saves the pose of the statue at {@code pos} under a name, replacing one of the same name if told to. */
    public record Save(BlockPos pos, String name, FigurePose pose, boolean replace) implements CustomPacketPayload {
        public static final Type<Save> TYPE = new Type<>(SableSailing.rl("save_pose"));
        static final StreamCodec<ByteBuf, Save> CODEC = StreamCodec.composite(BlockPos.STREAM_CODEC, Save::pos, NAME,
                Save::name, FigurePose.STREAM_CODEC, Save::pose, ByteBufCodecs.BOOL, Save::replace, Save::new);

        @Override
        public Type<Save> type() {
            return TYPE;
        }
    }

    /** Deletes a saved pose, named by its key. */
    public record Delete(StatueModel model, String key) implements CustomPacketPayload {
        public static final Type<Delete> TYPE = new Type<>(SableSailing.rl("delete_pose"));
        static final StreamCodec<ByteBuf, Delete> CODEC = StreamCodec.composite(MODEL, Delete::model, TEXT,
                Delete::key, Delete::new);

        @Override
        public Type<Delete> type() {
            return TYPE;
        }
    }

    /** Puts back a pose this player just deleted. */
    public record Undo(StatueModel model, String key) implements CustomPacketPayload {
        public static final Type<Undo> TYPE = new Type<>(SableSailing.rl("undo_delete_pose"));
        static final StreamCodec<ByteBuf, Undo> CODEC = StreamCodec.composite(MODEL, Undo::model, TEXT, Undo::key,
                Undo::new);

        @Override
        public Type<Undo> type() {
            return TYPE;
        }
    }

    /** Whether a pose was deleted, for the screen to offer to undo it, or was put back. */
    public record Deleted(String key, String name, boolean deleted, boolean restored) implements CustomPacketPayload {
        public static final Type<Deleted> TYPE = new Type<>(SableSailing.rl("pose_deleted"));
        static final StreamCodec<ByteBuf, Deleted> CODEC = StreamCodec.composite(TEXT, Deleted::key, NAME,
                Deleted::name, ByteBufCodecs.BOOL, Deleted::deleted, ByteBufCodecs.BOOL, Deleted::restored,
                Deleted::new);

        @Override
        public Type<Deleted> type() {
            return TYPE;
        }
    }

    /** A saved pose as one player sees it: whether it is theirs, and whether they may delete it. */
    public record Entry(String key, String name, String owner, boolean mine, boolean deletable, FigurePose pose) {
        static final StreamCodec<ByteBuf, Entry> CODEC = StreamCodec.composite(TEXT, Entry::key, NAME, Entry::name,
                TEXT, Entry::owner, ByteBufCodecs.BOOL, Entry::mine, ByteBufCodecs.BOOL, Entry::deletable,
                FigurePose.STREAM_CODEC, Entry::pose, Entry::new);
    }

    /** The poses saved for a model. */
    public record Listing(StatueModel model, List<Entry> entries) implements CustomPacketPayload {
        public static final Type<Listing> TYPE = new Type<>(SableSailing.rl("saved_pose_listing"));
        static final StreamCodec<ByteBuf, Listing> CODEC = StreamCodec.composite(MODEL, Listing::model,
                Entry.CODEC.apply(ByteBufCodecs.list(MAX_LISTED)), Listing::entries, Listing::new);

        @Override
        public Type<Listing> type() {
            return TYPE;
        }
    }

    /**
     * How saving a pose went; how many poses each player may keep, for when they have too many; and when the name is
     * taken, the pose saved under it, for the screen to show beside the new one as it asks whether to replace it.
     */
    public record Saved(SavedPoses.Result result, String name, int limit, Optional<FigurePose> existing)
            implements CustomPacketPayload {
        public static final Type<Saved> TYPE = new Type<>(SableSailing.rl("pose_saved"));
        private static final StreamCodec<ByteBuf, SavedPoses.Result> RESULT = ByteBufCodecs.VAR_INT.map(
                ordinal -> SavedPoses.Result.values()[Math.floorMod(ordinal, SavedPoses.Result.values().length)],
                Enum::ordinal);
        static final StreamCodec<ByteBuf, Saved> CODEC = StreamCodec.composite(RESULT, Saved::result, NAME,
                Saved::name, ByteBufCodecs.VAR_INT, Saved::limit, ByteBufCodecs.optional(FigurePose.STREAM_CODEC),
                Saved::existing, Saved::new);

        @Override
        public Type<Saved> type() {
            return TYPE;
        }
    }

    /** The poses saved for a model as a player sees them. */
    public static Listing listing(ServerPlayer player, StatueModel model) {
        List<Entry> entries = new ArrayList<>();
        for (SavedPose pose : SavedPoses.list(player.server, model)) {
            entries.add(new Entry(pose.key(), pose.name(), pose.owner(), pose.ownerId().equals(player.getUUID()),
                    SavedPoses.mayDelete(player, pose), pose.pose()));
        }
        return new Listing(model, entries);
    }

    private static void handleRequest(Request request, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && SavedPoses.mayAsk(player.getUUID())) {
            SavedPoses.refresh(player.server);
            PacketDistributor.sendToPlayer(player, listing(player, request.model));
        }
    }

    private static void handleSave(Save save, IPayloadContext context) {
        if (!(context.player() instanceof ServerPlayer player) || !SavedPoses.mayAsk(player.getUUID())) {
            return;
        }
        SavedPoses.refresh(player.server);
        SavedPoses.Result result = mayPose(player, save.pos, save.pose)
                ? SavedPoses.save(player, save.name, save.pose, save.replace) : SavedPoses.Result.FAILED;
        SavedPose existing = result == SavedPoses.Result.TAKEN
                ? SavedPoses.findOwn(player.server, player.getUUID(), save.name) : null;
        PacketDistributor.sendToPlayer(player, new Saved(result, save.name, SavedPoses.maxPerPlayer(),
                Optional.ofNullable(existing).map(SavedPose::pose)));
        PacketDistributor.sendToPlayer(player, listing(player, save.pose.model()));
    }

    /** Only from a statue of the pose's own model that the player is at, as when posing it. */
    private static boolean mayPose(ServerPlayer player, BlockPos pos, FigurePose pose) {
        Level level = player.level();
        return level.isLoaded(pos) && level.getBlockEntity(pos) instanceof StatueBlockEntity statue
                && statue.model() == pose.model() && player.canInteractWithBlock(pos, 4);
    }

    private static void handleDelete(Delete delete, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && SavedPoses.mayAsk(player.getUUID())) {
            SavedPose pose = SavedPoses.find(player.server, delete.key);
            boolean deleted = SavedPoses.delete(player, delete.key);
            PacketDistributor.sendToPlayer(player, new Deleted(delete.key, pose == null ? "" : pose.name(), deleted,
                    false));
            PacketDistributor.sendToPlayer(player, listing(player, delete.model));
        }
    }

    private static void handleUndo(Undo undo, IPayloadContext context) {
        if (context.player() instanceof ServerPlayer player && SavedPoses.mayAsk(player.getUUID())) {
            boolean restored = SavedPoses.undoDelete(player, undo.key);
            PacketDistributor.sendToPlayer(player, new Deleted(undo.key, "", false, restored));
            PacketDistributor.sendToPlayer(player, listing(player, undo.model));
        }
    }
}
