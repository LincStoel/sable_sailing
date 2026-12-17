package com.lincstoel.sablesailing.client;

import com.lincstoel.sablesailing.hull.ShownPocket;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;

/** Where players look from, as far as hulls are concerned. */
public final class HullCamera {
    private HullCamera() {
    }

    /** Whether it is below the top of the water that has got into a hull, as that is drawn. */
    public static boolean isUnderWater(Camera camera) {
        ClientLevel level = Minecraft.getInstance().level;
        return level != null && camera.isInitialized() && ShownPocket.isUnderWater(level, camera.getPosition(),
                camera.getPartialTickTime(), ship -> ((ClientSubLevel) ship).renderPose());
    }
}
