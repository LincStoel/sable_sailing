package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.contraptions.glue.SuperGlueEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Clearable;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Holds the blocks of one stretch of a furled sail, and the glue that joins them if it is the stretch at the winch. */
public class FurledSailBlockEntity extends BlockEntity implements Clearable {
    private final List<PackedSailBlock> sails = new ArrayList<>();
    private final List<AABB> glue = new ArrayList<>();
    private BlockPos winch = BlockPos.ZERO;
    /** Which way the block faced when the offsets above were written. */
    private Direction storedFacing;
    private Direction storedAlong;

    public FurledSailBlockEntity(BlockPos pos, BlockState state) {
        super(SailingRegistry.FURLED_SAIL_BE.get(), pos, state);
        storedFacing = state.getValue(FurledSailBlock.FACING);
        storedAlong = state.getValue(FurledSailBlock.ALONG);
    }

    /** @param winch the winch that rolled the sail up, from this block */
    void store(BlockPos winch, List<PackedSailBlock> sails, List<AABB> glue) {
        this.winch = winch;
        this.sails.addAll(sails);
        this.glue.addAll(glue);
        setChanged();
    }

    boolean belongsTo(BlockPos winchPos) {
        return worldPosition.offset(winch.rotate(turned())).equals(winchPos);
    }

    List<PackedSailBlock> sails() {
        Rotation turned = turned();
        return sails.stream().map(sail -> sail.rotate(turned)).toList();
    }

    /** The boxes of super glue, from this block. */
    List<AABB> glue() {
        Rotation turned = turned();
        return glue.stream().map(box -> turn(box, turned)).toList();
    }

    @Override
    public void clearContent() {
        sails.clear();
        glue.clear();
        setChanged();
    }

    void dropSails() {
        if (!(level instanceof ServerLevel server)) {
            return;
        }
        List<ItemStack> drops = new ArrayList<>();
        for (PackedSailBlock sail : sails) {
            BlockEntity data = sail.data() == null ? null
                    : BlockEntity.loadStatic(worldPosition, sail.state(), sail.data(), server.registryAccess());
            for (ItemStack stack : Block.getDrops(sail.state(), server, worldPosition, data)) {
                merge(drops, stack);
            }
        }
        clearContent();
        drops.forEach(stack -> Block.popResource(server, worldPosition, stack));
    }

    private static void merge(List<ItemStack> stacks, ItemStack added) {
        for (ItemStack stack : stacks) {
            if (ItemStack.isSameItemSameComponents(stack, added)) {
                int moved = Math.min(added.getCount(), stack.getMaxStackSize() - stack.getCount());
                stack.grow(moved);
                added.shrink(moved);
            }
        }
        if (!added.isEmpty()) {
            stacks.add(added);
        }
    }

    /** How far the block has been turned since its sail was rolled up. */
    private Rotation turned() {
        for (Rotation rotation : Rotation.values()) {
            if (rotation.rotate(storedFacing) == getBlockState().getValue(FurledSailBlock.FACING)
                    && rotation.rotate(storedAlong) == getBlockState().getValue(FurledSailBlock.ALONG)) {
                return rotation;
            }
        }
        return Rotation.NONE;
    }

    /** Turns a box about the middle of the block it is measured from. */
    private static AABB turn(AABB box, Rotation rotation) {
        return new AABB(turn(box.getMinPosition(), rotation), turn(box.getMaxPosition(), rotation));
    }

    private static Vec3 turn(Vec3 point, Rotation rotation) {
        double x = point.x - 0.5;
        double z = point.z - 0.5;
        return switch (rotation) {
            case NONE -> point;
            case CLOCKWISE_90 -> new Vec3(0.5 - z, point.y, 0.5 + x);
            case CLOCKWISE_180 -> new Vec3(0.5 - x, point.y, 0.5 - z);
            case COUNTERCLOCKWISE_90 -> new Vec3(0.5 + z, point.y, 0.5 - x);
        };
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag sailList = new ListTag();
        sails.forEach(sail -> sailList.add(sail.save()));
        tag.put("Sails", sailList);
        ListTag glueList = new ListTag();
        for (AABB box : glue) {
            CompoundTag boxTag = new CompoundTag();
            SuperGlueEntity.writeBoundingBox(boxTag, box);
            glueList.add(boxTag);
        }
        tag.put("Glue", glueList);
        tag.putLong("Winch", winch.asLong());
        tag.putInt("Facing", storedFacing.get3DDataValue());
        tag.putInt("Along", storedAlong.get3DDataValue());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        sails.clear();
        glue.clear();
        for (Tag sail : tag.getList("Sails", Tag.TAG_COMPOUND)) {
            sails.add(PackedSailBlock.load((CompoundTag) sail, registries));
        }
        for (Tag box : tag.getList("Glue", Tag.TAG_COMPOUND)) {
            glue.add(SuperGlueEntity.readBoundingBox((CompoundTag) box));
        }
        winch = BlockPos.of(tag.getLong("Winch"));
        if (tag.contains("Facing")) {
            storedFacing = Direction.from3DDataValue(tag.getInt("Facing"));
            storedAlong = Direction.from3DDataValue(tag.getInt("Along"));
        }
    }
}
