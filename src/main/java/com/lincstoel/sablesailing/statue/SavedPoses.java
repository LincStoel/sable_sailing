package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import net.minecraft.Util;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import org.jetbrains.annotations.Nullable;

/**
 * The poses players have saved, one file each in the world's {@code generated/sable_sailing/poses} folder, named for
 * whoever saved it and what they called it. The folder is looked over each time a player asks for the list, as Create's
 * schematic table looks over its folder, so that a file put there or taken away by hand shows; only files that changed
 * are read again.
 */
public final class SavedPoses {
    /** How many poses one player may keep when the server config hasn't been read, as in a unit test. */
    public static final int DEFAULT_MAX_PER_PLAYER = 100;
    /** Who may delete any player's poses, not just their own: operators, as for structure blocks. */
    public static final int OPERATOR_LEVEL = 2;

    public enum Result {
        SAVED, BAD_NAME, TAKEN, TOO_MANY, FAILED
    }

    private record Kept(Path file, long modified, SavedPose pose) {
    }

    @Nullable
    private static MinecraftServer loadedFor;
    private static final Map<String, Kept> poses = new HashMap<>();

    private SavedPoses() {
    }

    public static Path directory(MinecraftServer server) {
        return server.getWorldPath(LevelResource.GENERATED_DIR).normalize().resolve(SableSailing.MOD_ID).resolve("poses");
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        forget();
    }

    /** Reads the folder again when next wanted. */
    public static void forget() {
        loadedFor = null;
        poses.clear();
        deleted.clear();
    }

    public static int maxPerPlayer() {
        return SailingConfig.SPEC.isLoaded() ? SailingConfig.MAX_SAVED_POSES.get() : DEFAULT_MAX_PER_PLAYER;
    }

    private static Map<String, Kept> poses(MinecraftServer server) {
        if (loadedFor != server) {
            loadedFor = server;
            refresh(server);
        }
        return poses;
    }

    /** Looks over the folder for files added, changed or taken away since it was last read. */
    public static void refresh(MinecraftServer server) {
        if (loadedFor != server) {
            loadedFor = server;
        }
        Path directory = directory(server);
        Map<String, Kept> found = new HashMap<>();
        if (Files.isDirectory(directory)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.nbt")) {
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    String key = name.substring(0, name.length() - ".nbt".length()).toLowerCase(Locale.ROOT);
                    long modified = Files.getLastModifiedTime(file).toMillis();
                    Kept kept = poses.get(key);
                    if (kept == null || kept.modified != modified || !kept.file.equals(file)) {
                        kept = read(file, modified);
                    }
                    if (kept != null) {
                        found.put(key, kept);
                    }
                }
            } catch (IOException error) {
                SableSailing.LOGGER.warn("Couldn't read the saved poses in {}", directory, error);
                return;
            }
        }
        poses.clear();
        poses.putAll(found);
    }

    @Nullable
    private static Kept read(Path file, long modified) {
        try {
            SavedPose pose = SavedPose.load(NbtIo.readCompressed(file, NbtAccounter.unlimitedHeap()));
            if (pose == null) {
                SableSailing.LOGGER.warn("{} isn't a saved pose", file);
                return null;
            }
            return new Kept(file, modified, pose);
        } catch (IOException | RuntimeException error) {
            SableSailing.LOGGER.warn("Couldn't read the saved pose {}", file, error);
            return null;
        }
    }

    /** The poses saved for one model, by name. */
    public static List<SavedPose> list(MinecraftServer server, StatueModel model) {
        List<SavedPose> found = new ArrayList<>();
        for (Kept kept : poses(server).values()) {
            if (kept.pose.pose().model() == model) {
                found.add(kept.pose);
            }
        }
        found.sort(Comparator.comparing((SavedPose pose) -> pose.name().toLowerCase(Locale.ROOT))
                .thenComparing(pose -> pose.owner().toLowerCase(Locale.ROOT)));
        return found;
    }

    @Nullable
    public static SavedPose find(MinecraftServer server, String key) {
        Kept kept = poses(server).get(key);
        return kept == null ? null : kept.pose;
    }

    public static Result save(ServerPlayer player, String name, FigurePose pose, boolean replace) {
        return save(player.server, player.getUUID(), player.getGameProfile().getName(), name, pose, replace);
    }

    /**
     * Saves a pose under a name. If its owner has one by that name already, for any model and in any letter case, it
     * is replaced only when {@code replace} says to; otherwise the answer is {@link Result#TAKEN}, and the screen asks.
     * Replacing one doesn't count against how many a player may keep.
     */
    public static Result save(MinecraftServer server, UUID ownerId, String owner, String name, FigurePose pose,
            boolean replace) {
        if (!SavedPose.isValidName(name)) {
            return Result.BAD_NAME;
        }
        if (!pose.isFinite()) {
            return Result.FAILED;
        }
        Map<String, Kept> poses = poses(server);
        Kept existing = findOwnKept(poses, ownerId, name);
        String key = SavedPose.key(owner, name);
        Kept atKey = poses.get(key);
        // Another player whose name comes out the same in a file name, as only an offline server allows.
        if (atKey != null && !atKey.pose.ownerId().equals(ownerId)) {
            return Result.FAILED;
        }
        if (existing != null && !replace) {
            return Result.TAKEN;
        }
        if (existing == null && count(poses, ownerId) >= maxPerPlayer()) {
            return Result.TOO_MANY;
        }
        SavedPose saved = new SavedPose(name, owner, ownerId, pose);
        Path directory = directory(server);
        Path file = directory.resolve(SavedPose.fileName(owner, name) + ".nbt");
        // The name's characters can't leave the folder, but it costs nothing to be sure, as Create does for schematics.
        if (!file.normalize().startsWith(directory) || !file.normalize().getParent().equals(directory)) {
            SableSailing.LOGGER.warn("{} tried to save a pose outside the folder: {}", owner, name);
            return Result.BAD_NAME;
        }
        try {
            Files.createDirectories(directory);
            if (existing == null && Files.exists(file)) {
                return Result.TAKEN;
            }
            if (existing != null) {
                // Taken away first, so that a name changed only in case renames the file too.
                Files.deleteIfExists(existing.file);
                poses.values().remove(existing);
            }
            NbtIo.writeCompressed(saved.save(), file);
            poses.put(key, new Kept(file, Files.getLastModifiedTime(file).toMillis(), saved));
        } catch (IOException error) {
            SableSailing.LOGGER.warn("Couldn't save the pose {}", file, error);
            return Result.FAILED;
        }
        SableSailing.LOGGER.info("{} {} the {} pose {}", owner, existing == null ? "saved" : "replaced",
                pose.model().getSerializedName(), file.getFileName());
        return Result.SAVED;
    }

    /** A player's own pose by this name, whatever its letter case, or null. */
    @Nullable
    public static SavedPose findOwn(MinecraftServer server, UUID ownerId, String name) {
        Kept kept = findOwnKept(poses(server), ownerId, name);
        return kept == null ? null : kept.pose;
    }

    @Nullable
    private static Kept findOwnKept(Map<String, Kept> poses, UUID ownerId, String name) {
        for (Kept kept : poses.values()) {
            if (kept.pose.ownerId().equals(ownerId) && kept.pose.name().equalsIgnoreCase(name)) {
                return kept;
            }
        }
        return null;
    }

    private static int count(Map<String, Kept> poses, UUID ownerId) {
        int count = 0;
        for (Kept kept : poses.values()) {
            if (kept.pose.ownerId().equals(ownerId)) {
                count++;
            }
        }
        return count;
    }

    public static boolean mayDelete(ServerPlayer player, SavedPose pose) {
        return mayDelete(player.getUUID(), player.hasPermissions(OPERATOR_LEVEL), pose);
    }

    /** Whether someone may delete a pose: their own, or anyone's if they are an operator. */
    public static boolean mayDelete(UUID who, boolean operator, SavedPose pose) {
        return operator || pose.ownerId().equals(who);
    }

    public static boolean delete(ServerPlayer player, String key) {
        return delete(player.server, player.getUUID(), player.getGameProfile().getName(),
                player.hasPermissions(OPERATOR_LEVEL), key);
    }

    /** Deletes a pose and its file, if whoever asks may. */
    public static boolean delete(MinecraftServer server, UUID who, String name, boolean operator, String key) {
        Map<String, Kept> poses = poses(server);
        Kept kept = poses.get(key);
        if (kept == null || !mayDelete(who, operator, kept.pose)) {
            return false;
        }
        try {
            Files.deleteIfExists(kept.file);
        } catch (IOException error) {
            SableSailing.LOGGER.warn("Couldn't delete the pose {}", kept.file, error);
            return false;
        }
        poses.remove(key);
        deleted.put(key, new Deleted(kept, who, Util.getMillis() + UNDO_MILLIS));
        SableSailing.LOGGER.info("{} deleted {}'s pose {}", name, kept.pose.owner(), kept.file.getFileName());
        return true;
    }

    /**
     * How long a deleted pose can be put back by whoever deleted it. The screen offers it for less, so that an Undo
     * clicked at the last moment still arrives in time.
     */
    public static final long UNDO_MILLIS = 15_000;

    private record Deleted(Kept kept, UUID by, long until) {
    }

    private static final Map<String, Deleted> deleted = new HashMap<>();

    public static boolean undoDelete(ServerPlayer player, String key) {
        return undoDelete(player.server, player.getUUID(), player.getGameProfile().getName(), key);
    }

    /**
     * Puts back a pose just deleted, as it was, if the one who deleted it asks in time, nothing has been saved under its
     * name since, and its owner has room for it.
     */
    public static boolean undoDelete(MinecraftServer server, UUID who, String name, String key) {
        long now = Util.getMillis();
        deleted.values().removeIf(gone -> gone.until < now);
        Deleted gone = deleted.get(key);
        Map<String, Kept> poses = poses(server);
        if (gone == null || !gone.by.equals(who) || poses.containsKey(key)
                || findOwnKept(poses, gone.kept.pose.ownerId(), gone.kept.pose.name()) != null
                || count(poses, gone.kept.pose.ownerId()) >= maxPerPlayer()) {
            return false;
        }
        try {
            Files.createDirectories(gone.kept.file.getParent());
            NbtIo.writeCompressed(gone.kept.pose.save(), gone.kept.file);
            poses.put(key, new Kept(gone.kept.file, Files.getLastModifiedTime(gone.kept.file).toMillis(),
                    gone.kept.pose));
        } catch (IOException error) {
            SableSailing.LOGGER.warn("Couldn't put back the pose {}", gone.kept.file, error);
            return false;
        }
        deleted.remove(key);
        SableSailing.LOGGER.info("{} put back {}'s pose {}", name, gone.kept.pose.owner(), gone.kept.file.getFileName());
        return true;
    }
}
