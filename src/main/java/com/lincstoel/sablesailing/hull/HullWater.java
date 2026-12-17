package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The water that has got into a ship, for whoever is in it. The game itself only knows of water that is made of blocks.
 *
 * @param depth how far below the top of the water it is, in blocks
 */
public record HullWater(SubLevel ship, double depth) {
    /** How far above someone's feet to look, as those can be a little way into the floor of a ship that moves. */
    private static final double ANKLE = 0.1;

    /** The water at some place in the world, or null if it is dry or not in a hull. */
    @Nullable
    public static HullWater at(Level level, Vec3 pos) {
        return level.isClientSide ? ShownPocket.waterAt(level, pos) : ShipHull.waterAt(level, pos);
    }

    /** The water that someone stands or swims in, from their feet up, or null if there is none. */
    @Nullable
    public static HullWater around(Entity entity) {
        HullWater water = at(entity.level(), entity.position().add(0, ANKLE, 0));
        if (water != null) {
            return new HullWater(water.ship, water.depth + ANKLE);
        }
        // Their feet can be in a block that isn't part of the hold, such as one they are standing in the side of.
        double middle = entity.getBbHeight() / 2;
        water = at(entity.level(), entity.position().add(0, middle, 0));
        return water == null ? null : new HullWater(water.ship, water.depth + middle);
    }

    /** Where a place is on a ship that may be around it, or null if it isn't. */
    @Nullable
    static Vector3dc onShip(SubLevel ship, Pose3dc pose, Vec3 pos) {
        return ship.boundingBox().contains(pos.x, pos.y, pos.z)
                ? pose.transformPositionInverse(new Vector3d(pos.x, pos.y, pos.z)) : null;
    }
}
