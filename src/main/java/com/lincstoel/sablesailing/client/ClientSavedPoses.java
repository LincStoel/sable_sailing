package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.statue.SavedPosePayloads;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.client.settings.KeyModifier;
import org.lwjgl.glfw.GLFW;

/** The client's end of the Saved Poses drawer: what the server sends it, and the key held to delete poses. */
public final class ClientSavedPoses {
    /** Held over the Saved Poses drawer, turns each pose's picture into a button that deletes it. */
    public static final KeyMapping DELETE = new KeyMapping("key.sable_sailing.delete_pose", KeyConflictContext.GUI,
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_LEFT_SHIFT, "key.categories.sable_sailing");

    /** For the client harness, which can't hold a key down: acts as if the delete key were held. */
    static boolean deleteHeldForTests;

    private ClientSavedPoses() {
    }

    public static void registerKeys(RegisterKeyMappingsEvent event) {
        event.register(DELETE);
    }

    /**
     * Whether the delete key is held now. A screen gets key presses instead of the key mapping, so the keyboard is
     * asked directly.
     */
    static boolean deleteHeld() {
        if (deleteHeldForTests) {
            return true;
        }
        // Shift, the default, is a modifier itself: only a modifier added to the key must be held too.
        KeyModifier modifier = DELETE.getKeyModifier();
        if (modifier != KeyModifier.NONE && !modifier.isActive(KeyConflictContext.GUI)) {
            return false;
        }
        InputConstants.Key key = DELETE.getKey();
        long window = Minecraft.getInstance().getWindow().getWindow();
        return switch (key.getType()) {
            case KEYSYM -> key.getValue() != InputConstants.UNKNOWN.getValue()
                    && InputConstants.isKeyDown(window, key.getValue());
            case MOUSE -> GLFW.glfwGetMouseButton(window, key.getValue()) == GLFW.GLFW_PRESS;
            case SCANCODE -> false;
        };
    }

    public static void receive(SavedPosePayloads.Listing listing) {
        if (Minecraft.getInstance().screen instanceof StatueScreen screen) {
            screen.savedPoses().receive(listing);
        }
    }

    public static void receive(SavedPosePayloads.Deleted deleted) {
        if (Minecraft.getInstance().screen instanceof StatueScreen screen) {
            screen.savedPoses().receive(deleted);
        }
    }

    public static void receive(SavedPosePayloads.Saved saved) {
        if (Minecraft.getInstance().screen instanceof StatueScreen screen) {
            screen.savedPoses().receive(saved);
        }
    }
}
