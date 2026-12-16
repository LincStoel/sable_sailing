package com.lincstoel.sablesailing.wind;

import net.minecraft.util.Mth;

/** The client's copy of the wind, eased between the server's updates. It uses no client-only classes. */
public final class ClientWind {
    private static float heading;
    private static float speed;
    private static float previousHeading;
    private static float previousSpeed;
    private static float targetHeading;
    private static float targetSpeed;

    static void receive(float newHeading, float newSpeed) {
        targetHeading = newHeading;
        targetSpeed = newSpeed;
    }

    public static void tick() {
        previousHeading = heading;
        previousSpeed = speed;
        heading = Mth.rotLerp(0.1f, heading, targetHeading);
        speed = Mth.lerp(0.1f, speed, targetSpeed);
    }

    /** Where the wind blows towards, in degrees like a player's: 0 is south, 90 west. */
    public static float heading(float partialTick) {
        return Mth.rotLerp(partialTick, previousHeading, heading);
    }

    /** In blocks per second. */
    public static float speed(float partialTick) {
        return Mth.lerp(partialTick, previousSpeed, speed);
    }

    private ClientWind() {
    }
}
