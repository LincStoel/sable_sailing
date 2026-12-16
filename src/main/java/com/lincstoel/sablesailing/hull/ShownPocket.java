package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/** An air pocket on the client, with the water in it eased towards what the server last said. */
public final class ShownPocket {
    /** Weak, as leaving a world doesn't tell the blocks in it. */
    private static final Set<ShownPocket> ALL = Collections.newSetFromMap(new WeakHashMap<>());
    /** How many ticks the light on the water is good for. Looking it up is most of the work of drawing a big surface. */
    private static final int LIGHT_TICKS = 10;

    private final AirPocket pocket;
    private final DryRegion region;
    private double water;
    private double previousWater;

    /** The blocks that the top of the water is in, all in one layer. */
    @Nullable
    private List<BlockPos> surface;
    /** How brightly each of those is lit. */
    private int[] light = new int[0];
    private long lightUntil;
    private int surfaceLayer;
    private Direction surfaceUp;

    ShownPocket(AirPocket pocket) {
        this.pocket = pocket;
        region = new DryRegion(pocket);
        water = pocket.water();
        previousWater = water;
        ALL.add(this);
    }

    /** Whether a place is in the dry part of a hull that is open to the outside. */
    public static boolean isInOpenHull(Level level, Vec3 pos) {
        for (ShownPocket shown : ALL) {
            if (shown.pocket.isOpen() && shown.region.contains(level, pos)) {
                return true;
            }
        }
        return false;
    }

    AirPocket pocket() {
        return pocket;
    }

    /** Keeps the sea out from now on, instead of from the next tick. */
    void place(Level level) {
        region.update(level, water);
    }

    void tick(Level level) {
        previousWater = water;
        boolean instant = SailingConfig.FLOODING.get() != SailingConfig.Flooding.GRADUAL;
        water = instant || Math.abs(pocket.water() - water) < 0.01 ? pocket.water() : Mth.lerp(0.2, water, pocket.water());
        region.update(level, water);
    }

    void remove(Level level) {
        region.remove(level);
        ALL.remove(this);
    }

    /** Which of the ship's directions is up for the water. */
    public Direction up() {
        return pocket.up();
    }

    /** How far up its layer of blocks the top of the water is, or 0 if there is nothing to see. */
    public float surfaceHeight(float partialTick) {
        double now = Mth.lerp(partialTick, previousWater, water);
        if (now <= 0 || now >= pocket.size()) {
            return 0;
        }
        float waterLevel = pocket.waterLevel(now);
        // A layer that is exactly full has the surface on top of it, not at the bottom of the next one.
        int layer = Mth.ceil(waterLevel) - 1;
        if (surface == null || layer != surfaceLayer || up() != surfaceUp) {
            surfaceLayer = layer;
            surfaceUp = up();
            List<BlockPos> blocks = new ArrayList<>();
            pocket.forEachInLayer(layer, blocks::add);
            surface = blocks;
            lightUntil = 0;
        }
        return waterLevel - layer;
    }

    /** The blocks that the top of the water is in, as of the last call to {@link #surfaceHeight}. */
    public List<BlockPos> surface() {
        return surface == null ? List.of() : surface;
    }

    /** How brightly each block of {@link #surface} is lit, which is only looked up now and then. */
    public int[] light(long time, ToIntFunction<BlockPos> lookUp) {
        if (time >= lightUntil || time < lightUntil - LIGHT_TICKS) {
            lightUntil = time + LIGHT_TICKS;
            light = surface().stream().mapToInt(lookUp).toArray();
        }
        return light;
    }
}
