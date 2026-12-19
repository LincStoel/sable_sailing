package com.lincstoel.sablesailing.statue;

import java.util.Locale;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import org.jetbrains.annotations.Nullable;

/**
 * A pose a player saved by name from the posing screen, kept as a file in the world's {@code generated} folder as
 * structure blocks keep structures. It never faces any way: the statue it is put on keeps its own facing.
 */
public record SavedPose(String name, String owner, UUID ownerId, FigurePose pose) {
    public static final int MAX_NAME_LENGTH = 32;
    /** Far longer than any player's name, but short enough to send. */
    public static final int MAX_OWNER_LENGTH = 64;
    /** Besides letters and digits, what a name may have: nothing a file name can't. */
    private static final String PUNCTUATION = " -_'!&(),";

    public SavedPose {
        pose = pose.copy();
        pose.setYaw(0);
    }

    /** Whether a name may have this character in it. */
    public static boolean allowed(int c) {
        return Character.isLetterOrDigit(c) || PUNCTUATION.indexOf(c) >= 0;
    }

    /** Whether a name can be saved: up to {@link #MAX_NAME_LENGTH} allowed characters, not starting or ending blank. */
    public static boolean isValidName(String name) {
        return !name.isEmpty() && name.length() <= MAX_NAME_LENGTH && name.strip().equals(name)
                && name.chars().allMatch(SavedPose::allowed);
    }

    /** The file it is kept in, without {@code .nbt}: its owner's name then its own, as {@code Steve-Wave}. */
    public static String fileName(String owner, String name) {
        StringBuilder safe = new StringBuilder();
        // Player names are letters, digits and underscores, but an offline server takes others.
        owner.chars().forEach(c -> safe.append(c < 128 && (Character.isLetterOrDigit(c) || c == '_') ? (char) c : '_'));
        return safe + "-" + name;
    }

    /** What tells it from every other saved pose, as file names do on Windows: its file name in lower case. */
    public static String key(String owner, String name) {
        return fileName(owner, name).toLowerCase(Locale.ROOT);
    }

    public String key() {
        return key(owner, name);
    }

    public CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putString("Name", name);
        tag.putString("Owner", owner);
        tag.putUUID("OwnerId", ownerId);
        tag.put("Pose", pose.save());
        return tag;
    }

    /**
     * The pose kept in a file, or null if it isn't one, or has a name or owner that the game wouldn't have saved, as a
     * file made by hand might: one too long to send would cut off whoever opened the drawer.
     */
    @Nullable
    public static SavedPose load(CompoundTag tag) {
        if (!tag.contains("Name", Tag.TAG_STRING) || !tag.contains("Owner", Tag.TAG_STRING) || !tag.hasUUID("OwnerId")
                || !tag.contains("Pose", Tag.TAG_COMPOUND)) {
            return null;
        }
        String owner = tag.getString("Owner");
        if (!isValidName(tag.getString("Name")) || owner.isEmpty() || owner.length() > MAX_OWNER_LENGTH) {
            return null;
        }
        FigurePose pose = FigurePose.load(tag.getCompound("Pose"));
        if (!pose.isFinite()) {
            return null;
        }
        return new SavedPose(tag.getString("Name"), owner, tag.getUUID("OwnerId"), pose);
    }
}
