package com.lincstoel.sablesailing.client;

import org.joml.Matrix4f;
import org.joml.Quaternionf;

/**
 * The turn of the posing screen's camera, as a matrix from the platform's space to the screen's, about the point the
 * camera looks at. The screen's y points down and its z toward the player, as when vanilla draws entities in the
 * inventory.
 */
final class OrbitView {
    /**
     * @param scale screen pixels to a block
     * @param yaw   degrees the camera has gone round the platform; at 180 it looks at the platform's front
     * @param pitch degrees it is tilted; below 0 it looks down from above
     */
    static Matrix4f matrix(float scale, float yaw, float pitch) {
        return new Matrix4f().scaling(scale, scale, -scale).rotate(new Quaternionf().rotateZ((float) Math.PI)
                .rotateX((float) Math.toRadians(pitch)).rotateY((float) Math.toRadians(yaw)));
    }

    private OrbitView() {
    }
}
