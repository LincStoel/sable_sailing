package com.lincstoel.sablesailing.fishing;

import com.lincstoel.sablesailing.SailingRegistry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Entity;

/** Where clients learn how long a bobber's line is, kept apart so that servers never load the client's classes. */
final class ClientTrollingLine {
    static void receive(int bobber, float length) {
        ClientLevel level = Minecraft.getInstance().level;
        Entity entity = level == null ? null : level.getEntity(bobber);
        if (entity != null) {
            entity.setData(SailingRegistry.LINE_LENGTH, length);
        }
    }

    private ClientTrollingLine() {
    }
}
