package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionRegion;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import java.util.Set;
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
    /** Whether the sea is hidden from it. Only ever so on clients. */
    private boolean drawn;

    DryRegion(AirPocket pocket) {
        this.pocket = pocket;
    }

    /** Makes a new region if the water inside has covered or uncovered a layer since the last one. */
    void update(Level level, double water) {
        int nowFlooded = (int) pocket.waterLevel(water);
        boolean draw = level.isClientSide && SailingConfig.SHOW_HULLS.get();
        if (nowFlooded == floodedLayers && pocket.up() == up && draw == drawn) {
            return;
        }
        remove(level);
        drawn = draw;
        floodedLayers = nowFlooded;
        up = pocket.up();
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        BoundedBitVolume3i volume = water >= pocket.size() ? null : pocket.dryVolume(nowFlooded);
        if (container == null || volume == null) {
            return;
        }
        if (level.isClientSide && !draw) {
            // Sable only looks at it to see who is in the dry. Adding it the usual way would draw it as well.
            region = new WaterOcclusionRegion(volume);
            undrawn(container).add(region);
        } else {
            region = container.addRegion(volume);
        }
    }

    @SuppressWarnings("unchecked")
    private static Set<WaterOcclusionRegion> undrawn(WaterOcclusionContainer<?> container) {
        return (Set<WaterOcclusionRegion>) container.getRegions();
    }

    boolean contains(Level level, Vec3 pos) {
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        return container != null && region != null && container.getOccludingRegion(pos) == region;
    }

    void remove(Level level) {
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(level);
        if (container != null && region != null) {
            if (level.isClientSide && !drawn) {
                undrawn(container).remove(region);
            } else {
                container.removeRegion(region);
            }
        }
        region = null;
        floodedLayers = -1;
    }
}
