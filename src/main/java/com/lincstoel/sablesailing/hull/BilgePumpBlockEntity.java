package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.utility.CreateLang;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import net.createmod.catnip.lang.LangBuilder;
import net.createmod.catnip.lang.LangNumberFormat;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import org.jetbrains.annotations.Nullable;

public class BilgePumpBlockEntity extends KineticBlockEntity implements BlockEntitySubLevelActor {
    /** Null until the pump has found itself on a ship. */
    @Nullable
    private ShipHull hull;
    private int sentRevision = -1;
    private int sentShape = -1;
    /** Whether players have yet to be told the shape of the pockets, and not just how much water is in them. */
    private boolean shapeUnsent = true;
    /** When they last were, or negative if that has been dealt with. Anything else sent in the same tick repeats it. */
    private long shapeSentAt = -1;
    /** Set while writing down only the water. */
    private boolean waterOnly;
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
    /** How fast that is rising, in blocks per second. */
    private float flow;
    /** Whether the pump is turning and has water to draw. */
    private boolean draining;
    private BilgeOutlet outlet;

    /** The pockets as players see them. Only the ship's leading pump has any. */
    private List<ShownPocket> shown = new ArrayList<>();
    /** Which shape those are, as numbered by the server. */
    private int shownShape = -1;
    private final DryMask mask = new DryMask();

    public BilgePumpBlockEntity(BlockPos pos, BlockState state) {
        super(SailingRegistry.BILGE_PUMP_BE.get(), pos, state);
        setLazyTickRate(5);
    }

    @Override
    public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
        super.addBehaviours(behaviours);
        outlet = new BilgeOutlet(this);
        behaviours.add(outlet);
    }

    public IFluidHandler water() {
        return outlet.water();
    }

    boolean isDraining() {
        return draining;
    }

    // On the server

    @Override
    public void onSpeedChanged(float previousSpeed) {
        super.onSpeedChanged(previousSpeed);
        if (Math.abs(previousSpeed) != Math.abs(getSpeed())) {
            outlet.onSpeedChanged();
        }
    }

    @Override
    public void sable$tick(ServerSubLevel ship) {
        hull = ShipHull.tick(ship, this);
        boolean lead = hull.isLead(this);
        if (shapeSentAt >= 0 && level.getGameTime() > shapeSentAt) {
            shapeUnsent = false;
            shapeSentAt = -1;
        }
        if (hull.shape() != sentShape || lead != wasLead) {
            sentShape = hull.shape();
            shapeUnsent = true;
            shapeSentAt = -1;
        }
        boolean drainingNow = getSpeed() != 0 && hull.isDraining();
        if (hull.revision() != sentRevision || hull.status() != status || lead != wasLead || drainingNow != draining) {
            draining = drainingNow;
            sentRevision = hull.revision();
            status = hull.status();
            wasLead = lead;
            air = hull.pockets().stream().mapToInt(AirPocket::size).sum();
            water = Mth.ceil(hull.pockets().stream().mapToDouble(AirPocket::water).sum());
            flow = (float) hull.flow();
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
                draining = false;
                sentRevision = -1;
                notifyUpdate();
            }
        }
    }

    /**
     * The shape of a big hull takes a while to send and to read, and water moving about in it has players told about it
     * again and again. So this leaves the shape out if they have it. Those who have just come near get {@link #getUpdateTag}.
     */
    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        waterOnly = hull != null && !shapeUnsent;
        try {
            return super.getUpdatePacket();
        } finally {
            waterOnly = false;
            if (hull != null && shapeUnsent) {
                shapeSentAt = level.getGameTime();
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
        List<ShownPocket> seen = before.stream().flatMap(old -> old.parts().stream()).toList();
        shown = new ArrayList<>();
        boolean changed = false;
        for (AirPocket pocket : pockets) {
            ShownPocket same = before.stream().filter(old -> old.pocket().isSameSpace(pocket)).findFirst().orElse(null);
            if (same == null) {
                same = new ShownPocket(pocket);
                if (level != null) {
                    same.follow(seen);
                    // Now rather than in the next tick, or the sea would show for a moment.
                    same.place(level);
                }
                shown.add(same);
                changed = true;
            } else {
                before.remove(same);
                same.pocket().update(pocket);
                shown.add(same);
            }
        }
        List<ShownPocket> left = shown.stream().flatMap(pocket -> pocket.parts().stream()).toList();
        // Including those that were still being shown as their parts, as there is water to be felt in them too.
        Stream.concat(before.stream(), seen.stream()).filter(old -> !left.contains(old)).forEach(old -> old.remove(level));
        mask.update(shown, changed || !before.isEmpty());
        invalidateRenderBoundingBox();
    }

    private void showWater(ListTag waters) {
        for (int i = 0; i < Math.min(waters.size(), shown.size()); i++) {
            CompoundTag water = waters.getCompound(i);
            shown.get(i).pocket().update(water.getDouble("Water"), Direction.from3DDataValue(water.getByte("Up")));
        }
    }

    @Override
    public void tick() {
        super.tick();
        if (level.isClientSide) {
            boolean changed = false;
            for (ShownPocket pocket : shown) {
                changed |= pocket.tick(level);
            }
            mask.update(shown, changed);
        }
    }

    @Override
    public void invalidate() {
        super.invalidate();
        shown.forEach(pocket -> {
            pocket.parts().forEach(part -> part.remove(level));
            pocket.remove(level);
        });
        shown = new ArrayList<>();
        mask.remove();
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

    /** Says how the ship's hull is doing, below Create's own numbers. */
    @Override
    public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
        super.addToGoggleTooltip(tooltip, isPlayerSneaking);
        addLine(tooltip, 0, ChatFormatting.WHITE, "stats");
        switch (status) {
            case NOT_ON_SHIP -> addLine(tooltip, 0, ChatFormatting.GRAY, "not_on_ship");
            case SURVEYING -> addLine(tooltip, 0, ChatFormatting.GRAY, "surveying");
            case TOO_LARGE -> addLine(tooltip, 0, ChatFormatting.GRAY, "too_large");
            case READY -> {
                if (air == 0) {
                    addLine(tooltip, 0, ChatFormatting.GRAY, "no_air");
                } else {
                    addLine(tooltip, 0, ChatFormatting.GRAY, "air");
                    addLine(tooltip, 1, ChatFormatting.AQUA, "air.blocks", Math.max(0, air - water));
                    addLine(tooltip, 0, ChatFormatting.GRAY, "flooded");
                    LangBuilder flooded = line(ChatFormatting.AQUA, "flooded.percent", Mth.ceil(100f * water / air));
                    float rate = 100 * flow / air;
                    // Any slower would be shown as 0.
                    if (Math.abs(rate) >= 0.005f) {
                        flooded.space().add(line(ChatFormatting.GRAY, "flooded.rate",
                                (rate > 0 ? "+" : "") + LangNumberFormat.format(rate)));
                    }
                    flooded.forGoggles(tooltip, 1);
                }
            }
        }
        return true;
    }

    private static void addLine(List<Component> tooltip, int indent, ChatFormatting color, String key, Object... values) {
        line(color, key, values).forGoggles(tooltip, indent);
    }

    private static LangBuilder line(ChatFormatting color, String key, Object... values) {
        return CreateLang.builder().add(Component.translatable("sable_sailing.bilge_pump." + key, values).withStyle(color));
    }

    // Saving

    @Override
    protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
        super.write(tag, registries, clientPacket);
        if (clientPacket) {
            tag.putString("Status", status.name());
            tag.putInt("Air", air);
            tag.putInt("Water", water);
            tag.putFloat("Flow", flow);
            tag.putBoolean("Draining", draining);
            tag.putInt("Shape", hull == null ? -1 : hull.shape());
            if (waterOnly) {
                ListTag waters = new ListTag();
                if (hull.isLead(this)) {
                    hull.pockets().forEach(pocket -> waters.add(pocket.writeWater(new CompoundTag())));
                }
                tag.put("Waters", waters);
                return;
            }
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
            flow = tag.getFloat("Flow");
            draining = tag.getBoolean("Draining");
            if (!tag.contains("Waters")) {
                shownShape = tag.getInt("Shape");
                show(readPockets(pockets, worldPosition));
            } else if (tag.getInt("Shape") == shownShape) {
                showWater(tag.getList("Waters", Tag.TAG_COMPOUND));
            }
        } else {
            remembered = pockets;
            rememberedShip = tag.hasUUID("Ship") ? tag.getUUID("Ship") : null;
            rememberedPlace = NbtUtils.readBlockPos(tag, "Place").orElse(BlockPos.ZERO);
        }
    }
}
