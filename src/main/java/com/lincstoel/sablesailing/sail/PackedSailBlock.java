package com.lincstoel.sablesailing.sail;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

/**
 * One block of a rolled-up sail.
 *
 * @param offset where it goes when the sail is set, from the roll that holds it
 * @param data its block entity's data, if it has one
 */
record PackedSailBlock(BlockPos offset, BlockState state, @Nullable CompoundTag data) {
    PackedSailBlock rotate(Rotation rotation) {
        return rotation == Rotation.NONE ? this
                : new PackedSailBlock(offset.rotate(rotation), state.rotate(rotation), data);
    }

    CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        tag.putLong("Offset", offset.asLong());
        tag.put("State", NbtUtils.writeBlockState(state));
        if (data != null) {
            tag.put("Data", data);
        }
        return tag;
    }

    static PackedSailBlock load(CompoundTag tag, HolderLookup.Provider registries) {
        return new PackedSailBlock(BlockPos.of(tag.getLong("Offset")),
                NbtUtils.readBlockState(registries.lookupOrThrow(Registries.BLOCK), tag.getCompound("State")),
                tag.contains("Data") ? tag.getCompound("Data") : null);
    }
}
