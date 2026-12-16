package com.lincstoel.sablesailing.sail;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Simulated's honey glue, which Create's contraptions don't know about. It is looked up by name, as Simulated (part of
 * Create Aeronautics) may not be installed.
 */
final class HoneyGlue {
    private static final ResourceLocation ID = ResourceLocation.fromNamespaceAndPath("simulated", "honey_glue");
    /** Entities are found by their centre, so this has to reach the middle of the largest box a player can make. */
    private static final double REACH = 64;

    private final List<AABB> boxes;

    private HoneyGlue(List<AABB> boxes) {
        this.boxes = boxes;
    }

    /**
     * The honey glue around a sail. A box that also covers the winch is holding the ship together rather than the sail,
     * so it is left out, just as the Physics Assembler ignores the glue it stands in.
     */
    static HoneyGlue around(Level level, BlockPos sail, BlockPos winch) {
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(ID);
        if (type.isEmpty()) {
            return new HoneyGlue(List.of());
        }
        return new HoneyGlue(level.getEntitiesOfClass(Entity.class, SuperGlueEntity.span(sail, sail).inflate(REACH),
                        entity -> entity.getType() == type.get()).stream()
                .map(Entity::getBoundingBox)
                .filter(box -> !box.contains(Vec3.atCenterOf(winch)))
                .toList());
    }

    boolean joins(BlockPos a, BlockPos b) {
        for (AABB box : boxes) {
            if (box.contains(Vec3.atCenterOf(a)) && box.contains(Vec3.atCenterOf(b))) {
                return true;
            }
        }
        return false;
    }
}
