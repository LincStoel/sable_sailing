package com.lincstoel.sablesailing.sail;

import com.simibubi.create.content.contraptions.AssemblyException;
import java.util.Collection;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentUtils;
import net.minecraft.network.chat.MutableComponent;

/** Why a winch wouldn't take a sail, shown on the winch like any Create assembly error. */
final class SailAssemblyException extends AssemblyException {
    private static final int MAX_NAMES = 3;

    private final BlockPos position;

    private SailAssemblyException(Component message, BlockPos position) {
        super(message);
        this.position = position;
    }

    /**
     * @param names each kind of block that can't be part of a sail, of which only the first few are shown
     * @param first where one of them is
     */
    static SailAssemblyException incompatibleBlocks(Collection<Component> names, BlockPos first) {
        MutableComponent list = Component.empty()
                .append(ComponentUtils.formatList(names.stream().limit(MAX_NAMES).toList(), Component.literal(", ")));
        if (names.size() > MAX_NAMES) {
            list.append("...");
        }
        return new SailAssemblyException(Component.translatable("sable_sailing.assembly.incompatible_blocks", list), first);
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
