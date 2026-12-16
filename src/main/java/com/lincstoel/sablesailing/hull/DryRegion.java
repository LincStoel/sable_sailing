package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionRegion;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

/**
 * Has Sable keep the sea out of the dry part of an air pocket. On the server that lets people walk about in it instead of
 * swimming, and on the client it also hides the water.
 */
final class DryRegion {
    private final AirPocket pocket;
    @Nullable
    private WaterOcclusionRegion region;
    private int floodedLayers = -1;
    private Direction up;

    DryRegion(AirPocket pocket) {
        this.pocket = pocket;
    }

    /** Makes a new region if the water inside has covered or uncovered a layer since the last one. */
    void update(Level level, double water) {
        int nowFlooded = (int) pocket.waterLevel(water);
        if (nowFlooded == floodedLayers && pocket.up() == up) {
            return;
        }
        remove(level);
        floodedLayers = nowFlooded;
        up = pocket.up();
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        BoundedBitVolume3i volume = water >= pocket.size() ? null : pocket.dryVolume(nowFlooded);
        if (container != null && volume != null) {
            region = container.addRegion(volume);
        }
    }

    boolean contains(Level level, Vec3 pos) {
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        return container != null && region != null && container.getOccludingRegion(pos) == region;
    }

    void remove(Level level) {
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        if (container != null && region != null) {
            container.removeRegion(region);
        }
        region = null;
        floodedLayers = -1;
    }
}
