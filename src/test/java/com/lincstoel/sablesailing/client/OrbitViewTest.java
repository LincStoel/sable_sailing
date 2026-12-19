package com.lincstoel.sablesailing.client;

import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

/** Which way the posing screen's camera looks, and which way dragging it turns things. */
class OrbitViewTest {
    /** As the screen starts. */
    private static final float YAW = 210;
    private static final float PITCH = -20;

    private static Vector3f onScreen(float yaw, float pitch, Vector3f direction) {
        return OrbitView.matrix(1, yaw, pitch).transformDirection(direction);
    }

    @Test
    void upIsUpOnScreen() {
        assertTrue(onScreen(YAW, PITCH, new Vector3f(0, 1, 0)).y < 0, "The screen's y points down");
    }

    @Test
    void itStartsLookingAtTheFigureFromAboveAndInFront() {
        assertTrue(onScreen(YAW, PITCH, new Vector3f(0, 1, 0)).z > 0, "The top of the platform faces the player");
        assertTrue(onScreen(YAW, PITCH, new Vector3f(0, 0, 1)).z > 0, "The figure's front faces the player");
    }

    @Test
    void itIsNotAMirrorImage() {
        // Facing the player, the figure's right hand (to the west of a figure facing south) is on the player's left.
        Vector3f right = onScreen(180, 0, new Vector3f(-1, 0, 0));
        assertTrue(right.x < 0, right::toString);
    }

    /** Dragging the mouse carries the near side of what is being looked at along with it. */
    @Test
    void theNearSideFollowsTheMouse() {
        Matrix4f view = OrbitView.matrix(1, YAW, PITCH);
        Vector3f near = view.invert(new Matrix4f()).transformDirection(new Vector3f(0, 0, 1)).normalize();
        float step = 1;
        // Dragging right adds to the yaw.
        float before = OrbitView.matrix(1, YAW, PITCH).transformDirection(new Vector3f(near)).x;
        float after = OrbitView.matrix(1, YAW + step, PITCH).transformDirection(new Vector3f(near)).x;
        assertTrue(after > before);
        // Dragging down takes from the pitch.
        before = OrbitView.matrix(1, YAW, PITCH).transformDirection(new Vector3f(near)).y;
        after = OrbitView.matrix(1, YAW, PITCH - step).transformDirection(new Vector3f(near)).y;
        assertTrue(after > before);
    }
}
