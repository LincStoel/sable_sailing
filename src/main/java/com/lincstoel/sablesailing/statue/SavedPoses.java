package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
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
 * whoever saved it and what they called it. The folder is looked over when a player asks for the list, at most once a
 * second, as Create's schematic table looks over its folder, so that a file put there or taken away by hand shows; only
 * files that changed are read again. A file named for some other pose than the one inside, as a copy made by hand, is
 * left out, since the drawer deletes poses by the name their file should have.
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

    /** How often the folder is looked over at most, however often players ask for the list. */
    public static final long REFRESH_MILLIS = 1_000;
    /** How many requests a player may send at once, and how soon after each they may send one more. */
    public static final int REQUEST_BURST = 10;
    public static final long REQUEST_MILLIS = 250;

    @Nullable
    private static MinecraftServer loadedFor;
    private static long refreshedAt;
    private static final Map<String, Kept> poses = new HashMap<>();
    /**
     * Files in the folder that aren't poses the drawer can show, with when each was last changed, so that they are read
     * again only when changed: ones that can't be read, and ones named for some other pose than the one inside.
     */
    private static final Map<Path, Long> rejected = new HashMap<>();
    /** When each player may next send a request, as far as their budget goes. */
    private static final Map<UUID, Long> requestBudgets = new HashMap<>();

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
        refreshedAt = 0;
        poses.clear();
        rejected.clear();
        deleted.clear();
        requestBudgets.clear();
    }

    /**
     * Whether a player's request about saved poses is answered: a few at once, then one every
     * {@link #REQUEST_MILLIS}, so that a client sending them as fast as it can doesn't keep the server busy. The drawer
     * sends far fewer.
     */
    public static boolean mayAsk(UUID player) {
        return mayAsk(player, Util.getMillis());
    }

    static boolean mayAsk(UUID player, long now) {
        // When the budget would be full again: each request answered moves it on.
        long full = Math.max(requestBudgets.getOrDefault(player, now), now);
        if (full - now > (REQUEST_BURST - 1) * REQUEST_MILLIS) {
            return false;
        }
        requestBudgets.put(player, full + REQUEST_MILLIS);
        return true;
    }

    public static int maxPerPlayer() {
        return SailingConfig.SPEC.isLoaded() ? SailingConfig.MAX_SAVED_POSES.get() : DEFAULT_MAX_PER_PLAYER;
    }

    private static Map<String, Kept> poses(MinecraftServer server) {
        if (loadedFor != server) {
            reload(server);
        }
        return poses;
    }

    /**
     * Looks over the folder for files added, changed or taken away since it was last read, unless it was looked over
     * just now.
     */
    public static void refresh(MinecraftServer server) {
        refresh(server, Util.getMillis());
    }

    static void refresh(MinecraftServer server, long now) {
        if (loadedFor != server || now - refreshedAt >= REFRESH_MILLIS) {
            reload(server);
        }
    }

    private static void reload(MinecraftServer server) {
        loadedFor = server;
        refreshedAt = Util.getMillis();
        Path directory = directory(server);
        Map<String, Kept> found = new HashMap<>();
        Map<Path, Long> foundRejected = new HashMap<>();
        if (Files.isDirectory(directory)) {
            try (DirectoryStream<Path> files = Files.newDirectoryStream(directory, "*.nbt")) {
                for (Path file : files) {
                    String name = file.getFileName().toString();
                    String key = name.substring(0, name.length() - ".nbt".length()).toLowerCase(Locale.ROOT);
                    long modified = Files.getLastModifiedTime(file).toMillis();
                    Long rejectedAt = rejected.get(file);
                    if (rejectedAt != null && rejectedAt == modified) {
                        foundRejected.put(file, modified);
                        continue;
                    }
                    Kept kept = poses.get(key);
                    if (kept == null || kept.modified != modified || !kept.file.equals(file)) {
                        kept = read(file, modified);
                    }
                    // Deleting and putting back go by the key the drawer is given, so the file must be named for it.
                    if (kept != null && !kept.pose.key().equals(key)) {
                        SableSailing.LOGGER.warn("{} holds {}'s pose {}, so it would be named {}.nbt; it is left out",
                                file, kept.pose.owner(), kept.pose.name(),
                                SavedPose.fileName(kept.pose.owner(), kept.pose.name()));
                        kept = null;
                    }
                    if (kept != null) {
                        found.put(key, kept);
                    } else {
                        foundRejected.put(file, modified);
                    }
                }
            } catch (IOException error) {
                SableSailing.LOGGER.warn("Couldn't read the saved poses in {}", directory, error);
                return;
            }
        }
        poses.clear();
        poses.putAll(found);
        rejected.clear();
        rejected.putAll(foundRejected);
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
        String key = SavedPose.key(owner, name);
        Path directory = directory(server);
        Path file = directory.resolve(SavedPose.fileName(owner, name) + ".nbt");
        // A file put there since the folder was last looked over, which it is looked over again for.
        if (!poses.containsKey(key) && !rejected.containsKey(file) && Files.exists(file)) {
            reload(server);
        }
        Kept existing = findOwnKept(poses, ownerId, name);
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
        // The name's characters can't leave the folder, but it costs nothing to be sure, as Create does for schematics.
        if (!file.normalize().startsWith(directory) || !file.normalize().getParent().equals(directory)) {
            SableSailing.LOGGER.warn("{} tried to save a pose outside the folder: {}", owner, name);
            return Result.BAD_NAME;
        }
        try {
            Files.createDirectories(directory);
            if (existing == null && Files.exists(file)) {
                // A file there that isn't a pose the drawer shows, as one cut short by a crash: the screen asks
                // whether to replace it, without a picture, and it is kept beside the new one in case it matters.
                if (!replace || atKey != null) {
                    return Result.TAKEN;
                }
                Path aside = file.resolveSibling(file.getFileName() + ".unreadable");
                Files.move(file, aside, StandardCopyOption.REPLACE_EXISTING);
                rejected.remove(file);
                SableSailing.LOGGER.warn("{} replaced {}, which wasn't a pose that could be read; it is now {}", owner,
                        file.getFileName(), aside.getFileName());
            }
            Path written = writeAside(saved, file);
            if (existing != null) {
                // Taken away before the new one is moved in, so that a name changed only in case renames the file.
                Files.deleteIfExists(existing.file);
                poses.values().remove(existing);
            }
            moveIn(written, file);
            poses.put(key, new Kept(file, Files.getLastModifiedTime(file).toMillis(), saved));
        } catch (IOException error) {
            SableSailing.LOGGER.warn("Couldn't save the pose {}", file, error);
            return Result.FAILED;
        }
        SableSailing.LOGGER.info("{} {} the {} pose {}", owner, existing == null ? "saved" : "replaced",
                pose.model().getSerializedName(), file.getFileName());
        return Result.SAVED;
    }

    /**
     * Writes a pose to a file beside the one it is for, which {@link #moveIn} then puts in its place whole, so that a
     * crash while writing leaves the old file, or none, rather than half of one.
     */
    private static Path writeAside(SavedPose pose, Path file) throws IOException {
        Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
        NbtIo.writeCompressed(pose.save(), temporary);
        return temporary;
    }

    private static void moveIn(Path temporary, Path file) throws IOException {
        try {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (AtomicMoveNotSupportedException error) {
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
        }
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
            moveIn(writeAside(gone.kept.pose, gone.kept.file), gone.kept.file);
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
