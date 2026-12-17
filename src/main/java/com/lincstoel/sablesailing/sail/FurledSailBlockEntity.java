package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.contraptions.StructureTransform;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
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

/** Holds the blocks of one stretch of a furled sail, and the glue that joins them if it is the stretch at the winch. */
public class FurledSailBlockEntity extends BlockEntity implements Clearable {
    private final List<PackedSailBlock> sails = new ArrayList<>();
    private final List<AABB> glue = new ArrayList<>();
    private final List<AABB> honeyGlue = new ArrayList<>();
    private BlockPos winch = BlockPos.ZERO;
    /** How far the sail's furthest roll is from the one at the winch. */
    private int reach;
    /** Which way the block faced when the offsets above were written. */
    private Direction storedFacing;
    private Direction storedAlong;

    public FurledSailBlockEntity(BlockPos pos, BlockState state) {
        super(SailingRegistry.FURLED_SAIL_BE.get(), pos, state);
        storedFacing = state.getValue(FurledSailBlock.FACING);
        storedAlong = state.getValue(FurledSailBlock.ALONG);
    }

    /**
     * @param winch the winch that rolled the sail up, from this block
     * @param reach how far the sail's furthest roll is from the one at the winch
     */
    void store(BlockPos winch, int reach, List<PackedSailBlock> sails, List<AABB> glue, List<AABB> honeyGlue) {
        this.winch = winch;
        this.reach = reach;
        this.sails.addAll(sails);
        this.glue.addAll(glue);
        this.honeyGlue.addAll(honeyGlue);
        setChanged();
    }

    /** Where the winch that rolled the sail up is, or was. */
    BlockPos winch() {
        return worldPosition.offset(turn(winch, turns(), (pos, turn) -> turn.apply(pos)));
    }

    int reach() {
        return reach;
    }

    List<PackedSailBlock> sails() {
        List<StructureTransform> turns = turns();
        return sails.stream().map(sail -> turn(sail, turns, PackedSailBlock::turn)).toList();
    }

    /** The boxes of super glue, from this block. */
    List<AABB> glue() {
        return turned(glue);
    }

    List<AABB> honeyGlue() {
        return turned(honeyGlue);
    }

    private List<AABB> turned(List<AABB> boxes) {
        List<StructureTransform> turns = turns();
        return boxes.stream().map(box -> turn(box, turns, (part, turn) ->
                new AABB(turn.apply(part.getMinPosition()), turn.apply(part.getMaxPosition())))).toList();
    }

    @Override
    public void clearContent() {
        sails.clear();
        glue.clear();
        honeyGlue.clear();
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

    /**
     * How the block has been turned since its sail was rolled up. Turning about the vertical and then about one
     * horizontal axis reaches every way that it could be lying.
     */
    private List<StructureTransform> turns() {
        for (Axis axis : new Axis[]{Axis.X, Axis.Z}) {
            for (Rotation tilt : Rotation.values()) {
                for (Rotation spin : Rotation.values()) {
                    List<StructureTransform> turns = List.of(
                            new StructureTransform(BlockPos.ZERO, Axis.Y, spin, null),
                            new StructureTransform(BlockPos.ZERO, axis, tilt, null));
                    if (turn(storedFacing, turns, (side, turn) -> turn.rotateFacing(side)) == getBlockState().getValue(FurledSailBlock.FACING)
                            && turn(storedAlong, turns, (side, turn) -> turn.rotateFacing(side)) == getBlockState().getValue(FurledSailBlock.ALONG)) {
                        return turns;
                    }
                }
            }
        }
        return List.of();
    }

    private static <T> T turn(T thing, List<StructureTransform> turns, BiFunction<T, StructureTransform, T> apply) {
        for (StructureTransform turn : turns) {
            thing = apply.apply(thing, turn);
        }
        return thing;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        ListTag sailList = new ListTag();
        sails.forEach(sail -> sailList.add(sail.save()));
        tag.put("Sails", sailList);
        tag.put("Glue", HoneyGlue.save(glue));
        tag.put("HoneyGlue", HoneyGlue.save(honeyGlue));
        tag.putLong("Winch", winch.asLong());
        tag.putInt("Reach", reach);
        tag.putInt("Facing", storedFacing.get3DDataValue());
        tag.putInt("Along", storedAlong.get3DDataValue());
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        sails.clear();
        glue.clear();
        honeyGlue.clear();
        for (Tag sail : tag.getList("Sails", Tag.TAG_COMPOUND)) {
            sails.add(PackedSailBlock.load((CompoundTag) sail, registries));
        }
        glue.addAll(HoneyGlue.load(tag.getList("Glue", Tag.TAG_COMPOUND)));
        honeyGlue.addAll(HoneyGlue.load(tag.getList("HoneyGlue", Tag.TAG_COMPOUND)));
        winch = BlockPos.of(tag.getLong("Winch"));
        reach = tag.getInt("Reach");
        if (tag.contains("Facing")) {
            storedFacing = Direction.from3DDataValue(tag.getInt("Facing"));
            storedAlong = Direction.from3DDataValue(tag.getInt("Along"));
        }
    }
}
