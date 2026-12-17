package com.lincstoel.sablesailing.sail;

import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import java.util.List;
import java.util.Optional;
import net.createmod.catnip.math.VecHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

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

    static HoneyGlue around(Level level, BlockPos sail) {
        return new HoneyGlue(find(level, SuperGlueEntity.span(sail, sail)).stream().map(Entity::getBoundingBox).toList());
    }

    /** Every box that might reach into some part of the world. */
    static List<Entity> find(Level level, AABB part) {
        Optional<EntityType<?>> type = BuiltInRegistries.ENTITY_TYPE.getOptional(ID);
        return type.isEmpty() ? List.of()
                : level.getEntitiesOfClass(Entity.class, part.inflate(REACH), entity -> entity.getType() == type.get());
    }

    /** Puts a box into the world. Null if there is no such thing as honey glue any more. */
    @Nullable
    static Entity place(Level level, AABB box) {
        Entity glue = BuiltInRegistries.ENTITY_TYPE.getOptional(ID).map(type -> type.create(level)).orElse(null);
        if (glue == null) {
            return null;
        }
        // It is loaded as if it had been saved, as that is the only way to size it without Simulated's own classes.
        Vec3 pos = new Vec3(box.getCenter().x, box.minY, box.getCenter().z);
        CompoundTag tag = new CompoundTag();
        tag.put("Pos", VecHelper.writeNBT(pos));
        tag.put("From", VecHelper.writeNBT(box.getMinPosition().subtract(pos)));
        tag.put("To", VecHelper.writeNBT(box.getMaxPosition().subtract(pos)));
        glue.load(tag);
        level.addFreshEntity(glue);
        return glue;
    }

    /** Writes down boxes of either kind of glue. */
    static ListTag save(List<AABB> boxes) {
        ListTag list = new ListTag();
        for (AABB box : boxes) {
            CompoundTag tag = new CompoundTag();
            SuperGlueEntity.writeBoundingBox(tag, box);
            list.add(tag);
        }
        return list;
    }

    static List<AABB> load(ListTag list) {
        return list.stream().map(tag -> SuperGlueEntity.readBoundingBox((CompoundTag) tag)).toList();
    }

    /** Whether one box holds both blocks, as with super glue. */
    boolean joins(BlockPos a, BlockPos b) {
        for (AABB box : boxes) {
            if (box.contains(Vec3.atCenterOf(a)) && box.contains(Vec3.atCenterOf(b))) {
                return true;
            }
        }
        return false;
    }

    /** The boxes that hold a block. */
    List<AABB> holding(BlockPos pos) {
        return boxes.stream().filter(box -> box.contains(Vec3.atCenterOf(pos))).toList();
    }
}
