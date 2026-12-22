package com.lincstoel.sablesailing.client.ponder;

import java.util.Map;
import java.util.WeakHashMap;
import net.createmod.ponder.api.scene.SceneBuilder;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.element.PonderElementBase;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/**
 * The wind in a Ponder scene. Flagpoles there fly their banners in it rather than in the world's wind, which would point
 * them anywhere. It is an element of the scene so that it is ticked along with it, and rewinding starts it over.
 */
public final class SceneWind extends PonderElementBase {
    private static final Map<Level, SceneWind> WINDS = new WeakHashMap<>();

    private float heading;
    private float speed;
    private float previousHeading;
    private float previousSpeed;

    private SceneWind(float heading, float speed) {
        this.heading = previousHeading = heading;
        this.speed = previousSpeed = speed;
    }

    /** The wind of the scene a level belongs to, or null if it isn't one of Ponder's, or sets none. */
    @Nullable
    public static SceneWind in(Level level) {
        return WINDS.get(level);
    }

    /** As for the world's wind: in degrees, 0 blowing south and 90 west. */
    public float heading(float partialTick) {
        return Mth.rotLerp(partialTick, previousHeading, heading);
    }

    /** In blocks per second. */
    public float speed(float partialTick) {
        return Mth.lerp(partialTick, previousSpeed, speed);
    }

    @Override
    public void tick(PonderScene scene) {
        previousHeading = heading;
        previousSpeed = speed;
    }

    /** Has the wind blow from the start of a scene. */
    static void start(SceneBuilder scene, float heading, float speed) {
        scene.addInstruction(ponder -> {
            SceneWind wind = new SceneWind(heading, speed);
            ponder.addElement(wind);
            WINDS.put(ponder.getWorld(), wind);
        });
    }

    /** Turns the wind and changes its speed over a while, easing in and out, as the scene goes on. */
    static void change(SceneBuilder scene, float heading, float speed, int ticks) {
        scene.addInstruction(new Change(heading, speed, ticks));
    }

    private static final class Change extends TickingInstruction {
        private final float heading;
        private final float speed;
        private float fromHeading;
        private float fromSpeed;

        Change(float heading, float speed, int ticks) {
            super(false, ticks);
            this.heading = heading;
            this.speed = speed;
        }

        @Override
        protected void firstTick(PonderScene scene) {
            SceneWind wind = WINDS.get(scene.getWorld());
            fromHeading = wind == null ? heading : wind.heading;
            fromSpeed = wind == null ? speed : wind.speed;
        }

        @Override
        public void tick(PonderScene scene) {
            super.tick(scene);
            SceneWind wind = WINDS.get(scene.getWorld());
            if (wind != null) {
                float progress = ease(1 - remainingTicks / (float) totalTicks);
                wind.heading = fromHeading + Mth.wrapDegrees(heading - fromHeading) * progress;
                wind.speed = Mth.lerp(progress, fromSpeed, speed);
            }
        }
    }

    /** Slow at either end. */
    static float ease(float progress) {
        return progress * progress * (3 - 2 * progress);
    }
}
