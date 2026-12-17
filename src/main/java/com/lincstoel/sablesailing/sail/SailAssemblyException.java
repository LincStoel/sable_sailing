package com.lincstoel.sablesailing.sail;

import com.simibubi.create.content.contraptions.AssemblyException;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;

/** Why a winch wouldn't take a sail, shown on the winch like any Create assembly error. */
final class SailAssemblyException extends AssemblyException {
    private final BlockPos position;

    private SailAssemblyException(Component message, BlockPos position) {
        super(message);
        this.position = position;
    }

    static SailAssemblyException notASail(BlockPos pos, BlockState state) {
        return new SailAssemblyException(Component.translatable("sable_sailing.assembly.not_a_sail",
                state.getBlock().getName(), pos.getX(), pos.getY(), pos.getZ()), pos);
    }

    static SailAssemblyException noSail() {
        return new SailAssemblyException(Component.translatable("sable_sailing.assembly.no_sail"), null);
    }

    static SailAssemblyException gluedToWinch() {
        return new SailAssemblyException(Component.translatable("sable_sailing.assembly.glued_to_winch"), null);
    }

    static SailAssemblyException noRoom() {
        return new SailAssemblyException(Component.translatable("sable_sailing.assembly.no_room"), null);
    }

    @Override
    public boolean hasPosition() {
        return position != null;
    }

    @Override
    public BlockPos getPosition() {
        return position;
    }
}
