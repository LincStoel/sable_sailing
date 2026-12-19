package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SailingRegistry;
import java.util.EnumMap;
import java.util.Map;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.Clearable;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/** A statue's pose, what it wears and holds, and what its figure and platform are made to look like. */
public class StatueBlockEntity extends BlockEntity implements Clearable {
    /** What can be worn or held, in the order they are saved. */
    public static final EquipmentSlot[] SLOTS = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS,
            EquipmentSlot.FEET, EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.BODY};
    public static final BlockState FIGURE = Blocks.STONE.defaultBlockState();
    public static final BlockState PLATFORM = Blocks.SMOOTH_STONE.defaultBlockState();

    /** Which of the two parts a block's look is copied onto. */
    public enum Part {
        FIGURE, PLATFORM
    }

    private FigurePose pose = FigurePose.standing();
    private FigureRig rig = FigureRig.solve(pose);
    private final Map<EquipmentSlot, ItemStack> equipment = new EnumMap<>(EquipmentSlot.class);
    /** The blocks copied onto the figure and platform, or null for their own stone. */
    @Nullable
    private BlockState figureLook;
    @Nullable
    private BlockState platformLook;
    @Nullable
    private VoxelShape[] shapes;
    @Nullable
    private Direction shapesFacing;

    public StatueBlockEntity(BlockPos pos, BlockState state) {
        super(SailingRegistry.STATUE_BE.get(), pos, state);
    }

    public FigurePose getPose() {
        return pose;
    }

    public FigureRig rig() {
        return rig;
    }

    /** What the statue is carved as, which is set by its item and can't change while it stands. */
    public StatueModel model() {
        return pose.model();
    }

    /** Takes a pose of the statue's own model; one of another is ignored. */
    public void setPose(FigurePose pose) {
        if (pose.model() != model()) {
            return;
        }
        this.pose = pose.copy();
        rig = FigureRig.solve(this.pose);
        shapes = null;
        changed();
    }

    public Direction facing() {
        return getBlockState().getValue(StatueBlock.FACING);
    }

    /** The outline of one of its blocks, counted out from the platform's. */
    public VoxelShape outline(int segment) {
        Direction facing = facing();
        if (shapes == null || shapesFacing != facing) {
            shapes = FigureShapes.of(rig, facing);
            shapesFacing = facing;
        }
        return segment < shapes.length ? shapes[segment] : Shapes.empty();
    }

    public ItemStack getItem(EquipmentSlot slot) {
        return equipment.getOrDefault(slot, ItemStack.EMPTY);
    }

    public void setItem(EquipmentSlot slot, ItemStack stack) {
        if (stack.isEmpty()) {
            equipment.remove(slot);
        } else {
            equipment.put(slot, stack);
        }
        changed();
    }

    public boolean hasItem(EquipmentSlot slot) {
        return !getItem(slot).isEmpty();
    }

    /** What a part looks like: the block copied onto it, or its own stone. */
    public BlockState look(Part part) {
        BlockState copied = copiedLook(part);
        return copied != null ? copied : part == Part.FIGURE ? FIGURE : PLATFORM;
    }

    @Nullable
    public BlockState copiedLook(Part part) {
        return part == Part.FIGURE ? figureLook : platformLook;
    }

    public void setLook(Part part, @Nullable BlockState look) {
        if (part == Part.FIGURE) {
            figureLook = look;
        } else {
            platformLook = look;
        }
        changed();
    }

    /** Where a point in the world is in the platform's space. */
    public Vector3f toPlatform(Vec3 point) {
        Vec3 local = point.subtract(Vec3.atLowerCornerOf(worldPosition));
        return FigureRig.platformToBlock(facing()).invert()
                .transformPosition(new Vector3f((float) local.x, (float) local.y, (float) local.z));
    }

    /** Whether a point clicked on the statue, in the platform's space, is on the platform rather than the figure. */
    public static boolean onPlatform(Vector3f onPlatform) {
        float half = FigureRig.PLATFORM_HALF_WIDTH / 16 + 1e-3f;
        return onPlatform.y <= 1e-3f && Math.abs(onPlatform.x) <= half && Math.abs(onPlatform.z) <= half;
    }

    /** Where a point in the world is in the figure's model space. */
    public Vector3f toModel(Vec3 point) {
        return FigureRig.modelToPlatform(pose.yaw()).invert().transformPosition(toPlatform(point));
    }

    /**
     * Everything to be dropped when the statue is broken: what it wears and holds, and the blocks copied onto it.
     * Its pose goes with its item instead.
     */
    public void forEachContent(Consumer<ItemStack> drop) {
        for (EquipmentSlot slot : SLOTS) {
            if (hasItem(slot)) {
                drop.accept(getItem(slot));
            }
        }
        for (Part part : Part.values()) {
            BlockState copied = copiedLook(part);
            if (copied != null) {
                drop.accept(new ItemStack(copied.getBlock()));
            }
        }
    }

    // --- What its item keeps: the model and pose, through the loot table's copy_components ---

    @Override
    protected void applyImplicitComponents(DataComponentInput input) {
        super.applyImplicitComponents(input);
        StatueModel model = input.getOrDefault(SailingRegistry.STATUE_MODEL.get(), StatueModel.PLAYER);
        FigurePose posed = FigurePose.standing(model);
        FigurePose kept = input.get(SailingRegistry.FIGURE_POSE.get());
        // Only a pose of its model that stands, as one given by a command needn't.
        if (kept != null && kept.model() == model && kept.isFinite() && FigureRig.solve(kept).touchesBase()) {
            posed = kept.copy();
        }
        // Which way it faces is set by whoever places it.
        posed.setYaw(pose.yaw());
        pose = posed;
        rig = FigureRig.solve(pose);
        shapes = null;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components) {
        super.collectImplicitComponents(components);
        if (model() != StatueModel.PLAYER) {
            components.set(SailingRegistry.STATUE_MODEL.get(), model());
        }
        if (!pose.isStraight()) {
            FigurePose kept = pose.copy();
            kept.setYaw(0);
            components.set(SailingRegistry.FIGURE_POSE.get(), kept);
        }
    }

    @Override
    @SuppressWarnings("deprecation")
    public void removeComponentsFromTag(CompoundTag tag) {
        tag.remove("Pose");
    }

    /** Called on the old block when a ship or contraption carries the statue off, so nothing is left behind. */
    @Override
    public void clearContent() {
        equipment.clear();
        figureLook = null;
        platformLook = null;
    }

    private void changed() {
        setChanged();
        if (level != null) {
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.saveAdditional(tag, registries);
        tag.put("Pose", pose.save());
        CompoundTag items = new CompoundTag();
        for (EquipmentSlot slot : SLOTS) {
            if (hasItem(slot)) {
                items.put(slot.getName(), getItem(slot).save(registries));
            }
        }
        tag.put("Equipment", items);
        if (figureLook != null) {
            tag.put("FigureLook", NbtUtils.writeBlockState(figureLook));
        }
        if (platformLook != null) {
            tag.put("PlatformLook", NbtUtils.writeBlockState(platformLook));
        }
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
        super.loadAdditional(tag, registries);
        pose = FigurePose.load(tag.getCompound("Pose"));
        rig = FigureRig.solve(pose);
        shapes = null;
        equipment.clear();
        CompoundTag items = tag.getCompound("Equipment");
        for (EquipmentSlot slot : SLOTS) {
            ItemStack stack = ItemStack.parseOptional(registries, items.getCompound(slot.getName()));
            if (!stack.isEmpty()) {
                equipment.put(slot, stack);
            }
        }
        var blocks = registries.lookupOrThrow(Registries.BLOCK);
        figureLook = tag.contains("FigureLook") ? NbtUtils.readBlockState(blocks, tag.getCompound("FigureLook")) : null;
        platformLook = tag.contains("PlatformLook") ? NbtUtils.readBlockState(blocks, tag.getCompound("PlatformLook")) : null;
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
        return saveCustomOnly(registries);
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
