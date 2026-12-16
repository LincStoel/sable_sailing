package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.utility.CreateLang;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import org.jetbrains.annotations.Nullable;

public class BilgePumpBlockEntity extends KineticBlockEntity implements BlockEntitySubLevelActor {
    /** Null until the pump has found itself on a ship. */
    @Nullable
    private ShipHull hull;
    private int sentRevision = -1;
    private boolean wasLead;
    /** The pockets as they were saved, until the hull wants them back. */
    private ListTag remembered = new ListTag();
    /** Which ship they were saved on, and where on it the pump was. */
    @Nullable
    private UUID rememberedShip;
    private BlockPos rememberedPlace = BlockPos.ZERO;

    private ShipHull.Status status = ShipHull.Status.NOT_ON_SHIP;
    /** In blocks, over the whole ship. */
    private int air;
    private int water;

    /** The pockets as players see them. Only the ship's leading pump has any. */
    private List<ShownPocket> shown = new ArrayList<>();

    public BilgePumpBlockEntity(BlockPos pos, BlockState state) {
        super(SailingRegistry.BILGE_PUMP_BE.get(), pos, state);
        setLazyTickRate(5);
    }

    // On the server

    @Override
    public void sable$tick(ServerSubLevel ship) {
        hull = ShipHull.tick(ship, this);
        boolean lead = hull.isLead(this);
        if (hull.revision() != sentRevision || hull.status() != status || lead != wasLead) {
            sentRevision = hull.revision();
            status = hull.status();
            wasLead = lead;
            air = hull.pockets().stream().mapToInt(AirPocket::size).sum();
            water = Mth.ceil(hull.pockets().stream().mapToDouble(AirPocket::water).sum());
            notifyUpdate();
        }
    }

    @Override
    public void sable$physicsTick(ServerSubLevel ship, RigidBodyHandle body, double timeStep) {
        if (hull != null && hull.isLead(this)) {
            hull.pushUp(body, timeStep);
        }
    }

    @Override
    public void lazyTick() {
        super.lazyTick();
        if (!level.isClientSide && Sable.HELPER.getContaining(this) == null) {
            // The ship it was on, if any, has been turned back into ordinary blocks.
            remembered = new ListTag();
            hull = null;
            if (status != ShipHull.Status.NOT_ON_SHIP) {
                status = ShipHull.Status.NOT_ON_SHIP;
                sentRevision = -1;
                notifyUpdate();
            }
        }
    }

    /** How much water it can draw in a tick, in blocks. */
    double drawPerTick() {
        return Math.abs(getSpeed()) / 256 * SailingConfig.PUMP_RATE.get() / 20;
    }

    /** The ship's pockets as of when it was last saved, unless the pump has come from some other ship since. */
    List<AirPocket> rememberedPockets(ServerSubLevel ship) {
        if (!ship.getUniqueId().equals(rememberedShip)) {
            return List.of();
        }
        // The pump may have been moved about the ship, such as by a piston. The pockets stay where they were.
        return readPockets(remembered, worldPosition.offset(rememberedPlace.subtract(placeOn(ship))));
    }

    /** Where the pump is on a ship, which stays the same wherever Sable keeps the ship's blocks. */
    private BlockPos placeOn(ServerSubLevel ship) {
        return worldPosition.subtract(ship.getPlot().getChunkMin().getWorldPosition());
    }

    /** Sable has moved the pump along with the blocks around it, to the world or to a ship that has split off. */
    void onMovedWithBlocks() {
        if (Sable.HELPER.getContaining(this) instanceof ServerSubLevel ship) {
            rememberedShip = ship.getUniqueId();
            rememberedPlace = placeOn(ship);
        } else {
            remembered = new ListTag();
        }
    }

    private static List<AirPocket> readPockets(ListTag list, BlockPos origin) {
        List<AirPocket> pockets = new ArrayList<>();
        for (Tag tag : list) {
            AirPocket pocket = AirPocket.read((CompoundTag) tag, origin);
            if (pocket != null) {
                pockets.add(pocket);
            }
        }
        return pockets;
    }

    // On the client

    public List<ShownPocket> shownPockets() {
        return shown;
    }

    private void show(List<AirPocket> pockets) {
        List<ShownPocket> before = new ArrayList<>(shown);
        shown = new ArrayList<>();
        for (AirPocket pocket : pockets) {
            ShownPocket same = before.stream().filter(old -> old.pocket().isSameSpace(pocket)).findFirst().orElse(null);
            if (same == null) {
                shown.add(new ShownPocket(pocket));
            } else {
                before.remove(same);
                same.pocket().update(pocket);
                shown.add(same);
            }
        }
        before.forEach(old -> old.remove(level));
        invalidateRenderBoundingBox();
    }

    @Override
    public void tick() {
        super.tick();
        if (level.isClientSide) {
            shown.forEach(pocket -> pocket.tick(level));
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        shown.forEach(pocket -> pocket.remove(level));
        shown = new ArrayList<>();
    }

    /** The water can be anywhere in the ship. */
    @Override
    protected AABB createRenderBoundingBox() {
        AABB box = super.createRenderBoundingBox();
        for (ShownPocket pocket : shown) {
            CellBox space = pocket.pocket().space();
            box = box.minmax(new AABB(space.minX, space.minY, space.minZ, space.minX + space.sizeX,
                    space.minY + space.sizeY, space.minZ + space.sizeZ));
        }
        return box;
    }

    // Telling players

    /** How the ship's hull is doing, a line at a time. */
    List<Component> report() {
        return switch (status) {
            case NOT_ON_SHIP -> List.of(Component.translatable("sable_sailing.bilge_pump.not_on_ship"));
            case SURVEYING -> List.of(Component.translatable("sable_sailing.bilge_pump.surveying"));
            case TOO_LARGE -> List.of(Component.translatable("sable_sailing.bilge_pump.too_large"));
            case READY -> air == 0 ? List.of(Component.translatable("sable_sailing.bilge_pump.no_air"))
                    : List.of(Component.translatable("sable_sailing.bilge_pump.air", air),
                            Component.translatable("sable_sailing.bilge_pump.water", Mth.ceil(100f * water / air)));
        };
    }

    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        for (Component line : report()) {
            CreateLang.builder().add(line.copy().withStyle(ChatFormatting.GRAY)).forGoggles(tooltip);
        }
        return true;
    }

    // Saving

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            tag.putString("Status", status.name());
            tag.putInt("Air", air);
            tag.putInt("Water", water);
        }
        ListTag pockets = new ListTag();
        if (hull == null) {
            if (!clientPacket) {
                pockets = remembered;
            }
        } else if (!clientPacket || hull.isLead(this)) {
            // Every pump saves them, as there is no telling which will be the first one back.
            for (AirPocket pocket : hull.pockets()) {
                pockets.add(pocket.write(worldPosition));
            }
        }
        tag.put("Pockets", pockets);
        UUID ship = hull == null ? rememberedShip : hull.ship().getUniqueId();
        if (!clientPacket && ship != null) {
            tag.putUUID("Ship", ship);
            tag.put("Place", NbtUtils.writeBlockPos(hull == null ? rememberedPlace : placeOn(hull.ship())));
        }
    }

    @Override
    protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.read(tag, registries, clientPacket);
        ListTag pockets = tag.getList("Pockets", Tag.TAG_COMPOUND);
        if (clientPacket) {
            status = tag.contains("Status") ? ShipHull.Status.valueOf(tag.getString("Status"))
                    : ShipHull.Status.NOT_ON_SHIP;
            air = tag.getInt("Air");
            water = tag.getInt("Water");
            show(readPockets(pockets, worldPosition));
        } else {
            remembered = pockets;
            rememberedShip = tag.hasUUID("Ship") ? tag.getUUID("Ship") : null;
            rememberedPlace = NbtUtils.readBlockPos(tag, "Place").orElse(BlockPos.ZERO);
        }
    }
}
