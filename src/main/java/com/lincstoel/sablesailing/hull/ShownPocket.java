package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.SubLevel;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3dc;

/** An air pocket on the client, with the water in it eased towards what the server last said. */
public final class ShownPocket {
    /** Weak, as leaving a world doesn't tell the blocks in it. */
    private static final Set<ShownPocket> ALL = Collections.newSetFromMap(new WeakHashMap<>());
    /** How many ticks the light on the water is good for. Looking it up is most of the work of drawing a big surface. */
    private static final int LIGHT_TICKS = 10;

    private final AirPocket pocket;
    private final DryRegion region;
    private final SeaFaces seaFaces = new SeaFaces(this);
    /** While the water in it is still finding its level, the pockets it was made from are shown instead. */
    @Nullable
    private WaterFlow flow;
    /** The pocket that this one is shown instead of, if any. */
    @Nullable
    private ShownPocket whole;
    @Nullable
    private SubLevel ship;
    private double water;
    private double previousWater;

    /** The blocks that the top of the water is in, all in one layer. */
    @Nullable
    private List<BlockPos> surface;
    /** How brightly each of those is lit. */
    private int[] light = new int[0];
    private long lightUntil;
    /** Those beside the surface, which are also looked up now and then, as the blocks they are in can be turned around. */
    @Nullable
    private Nooks nooks;
    private long nooksUntil;
    private int surfaceLayer;
    private Direction surfaceUp;

    ShownPocket(AirPocket pocket) {
        this.pocket = pocket;
        region = new DryRegion(pocket);
        water = pocket.water();
        previousWater = water;
        ALL.add(this);
    }

    /** Has the water start out as it was shown until now, in whichever pockets this one has been made from or was part of. */
    void follow(List<ShownPocket> before) {
        if (SailingConfig.FLOODING.get() != SailingConfig.Flooding.GRADUAL) {
            return;
        }
        for (ShownPocket old : before) {
            if (old.up() == up() && pocket.space().countIn(old.pocket.space()) == pocket.space().cells.cardinality()) {
                water = old.pocket.waterIn(pocket.space(), old.water);
                previousWater = water;
                return;
            }
        }
        flow = WaterFlow.into(pocket, before);
        if (flow != null) {
            flow.parts().forEach(part -> part.whole = this);
        }
    }

    /** The pockets to show for this one: itself, or the ones it was made from. */
    public List<ShownPocket> parts() {
        return flow == null ? List.of(this) : flow.parts();
    }

    /** Whether a place is in the dry part of a hull that is open to the outside. */
    public static boolean isInOpenHull(Level level, Vec3 pos) {
        for (ShownPocket shown : ALL) {
            if ((shown.whole == null ? shown : shown.whole).pocket.isOpen() && shown.region.contains(level, pos)) {
                return true;
            }
        }
        return false;
    }

    /** The water at some place in the world, or null if it is dry or not in a hull. */
    @Nullable
    static HullWater waterAt(Level level, Vec3 pos) {
        for (ShownPocket shown : ALL) {
            Vector3dc at = shown.isOn(level) ? HullWater.onShip(shown.ship, shown.ship.lastPose(), pos) : null;
            double depth = at == null ? 0 : shown.depthAt(at, 1);
            if (depth > 0) {
                return new HullWater(shown.ship, depth);
            }
        }
        return null;
    }

    /**
     * Whether a place is drawn below the top of the water in a hull.
     *
     * @param pose how a ship is drawn
     */
    public static boolean isUnderWater(Level level, Vec3 pos, float partialTick, Function<SubLevel, Pose3dc> pose) {
        for (ShownPocket shown : ALL) {
            Vector3dc at = shown.isOn(level) ? HullWater.onShip(shown.ship, pose.apply(shown.ship), pos) : null;
            if (at != null && shown.depthAt(at, partialTick) > 0) {
                return true;
            }
        }
        return false;
    }

    /** Whether this is what there is to see of a pocket in that level, and not just a part of it. */
    private boolean isOn(Level level) {
        return whole == null && ship != null && ship.getLevel() == level && !ship.isRemoved();
    }

    /** How far below the top of the water shown in it a point is, or 0 if it is dry or somewhere else. */
    private double depthAt(Vector3dc pos, float partialTick) {
        for (ShownPocket part : parts()) {
            double depth = part.pocket.depthAt(ship.getLevel(), pos, part.water(partialTick));
            if (depth > 0) {
                return depth;
            }
            if (part.pocket.space().get(Mth.floor(pos.x()), Mth.floor(pos.y()), Mth.floor(pos.z()))) {
                return 0;
            }
        }
        // In a doorway that water is running through, it will soon be as high as everywhere.
        return flow == null ? 0 : pocket.depthAt(ship.getLevel(), pos, pocket.water());
    }

    AirPocket pocket() {
        return pocket;
    }

    /** Keeps the sea out from now on, instead of from the next tick. */
    void place(Level level) {
        lookAtSea(level);
        if (flow == null) {
            region.update(level, water);
        }
    }

    private void lookAtSea(Level level) {
        ship = Sable.HELPER.getContaining(level,
                new BlockPos(pocket.space().minX, pocket.space().minY, pocket.space().minZ));
        if (ship != null && SailingConfig.SHOW_HULLS.get()) {
            seaFaces.tick(level, ship.logicalPose());
        }
    }

    /** @return whether other blocks are dry than before */
    boolean tick(Level level) {
        lookAtSea(level);
        boolean instant = SailingConfig.FLOODING.get() != SailingConfig.Flooding.GRADUAL;
        if (flow != null) {
            if (!flow.tick() && !instant) {
                boolean changed = false;
                for (ShownPocket part : flow.parts()) {
                    changed |= part.region.update(level, part.water);
                }
                return changed;
            }
            flow.parts().forEach(part -> part.remove(level));
            flow = null;
            water = pocket.water();
        }
        ease(pocket.water(), instant ? 1 : 0.2, 0.003);
        return region.update(level, water);
    }

    /**
     * Brings the water some of the way to how much there should be, and the last bit of it at a steady pace: however little
     * there is left on a floor, it looks like a whole sheet of water.
     *
     * @param slowest how far the top of the water goes in a tick at the least, in blocks
     */
    void ease(double goal, double speed, double slowest) {
        previousWater = water;
        double step = Math.max(Math.abs(goal - water) * speed, slowest * pocket.surfaceSize(water));
        water = Math.abs(goal - water) <= step ? goal : water + Math.copySign(step, goal - water);
    }

    /** How much water is shown in it. */
    double water(float partialTick) {
        return Mth.lerp(partialTick, previousWater, water);
    }

    /** How high the water shown in it comes on the ship, if that is the right way up. Negative infinity if it is dry. */
    double surfaceY(float partialTick) {
        double now = water(partialTick);
        return now <= 0 ? Double.NEGATIVE_INFINITY : pocket.space().minY + pocket.waterLevel(now);
    }

    /** How deep a block of it is shown to be in water: 0 or less if it is dry, and 1 or more if it is full. */
    double depthAt(BlockPos pos, float partialTick) {
        for (ShownPocket part : parts()) {
            if (part.pocket.space().get(pos.getX(), pos.getY(), pos.getZ())) {
                return part.pocket.depthAt(pos, part.pocket.waterLevel(part.water(partialTick)));
            }
        }
        return 0;
    }

    /** Draws the sea where it stands in an opening, and any water that is running from one part to another. */
    public void drawQuads(Pose3dc pose, float partialTick, WaterQuads quads) {
        seaFaces.draw(pose, partialTick, quads);
        if (flow != null) {
            flow.draw(partialTick, quads);
        }
        parts().forEach(part -> part.drawNooks(partialTick, quads));
    }

    private void drawNooks(float partialTick, WaterQuads quads) {
        float height = surfaceHeight(partialTick);
        if (height <= 0 || up() != Direction.UP || ship == null) {
            return;
        }
        long time = ship.getLevel().getGameTime();
        if (nooks == null || time >= nooksUntil || time < nooksUntil - LIGHT_TICKS) {
            nooksUntil = time + LIGHT_TICKS;
            nooks = new Nooks(ship.getLevel(), pocket, surface());
        }
        nooks.draw(height, quads);
    }

    /** Adds every block that the sea is being kept out of. */
    void addDryBlocks(CellBox blocks) {
        parts().forEach(part -> part.region.addBlocks(blocks));
    }

    void remove(Level level) {
        region.remove(level);
        ALL.remove(this);
    }

    /** Which of the ship's directions is up for the water. */
    public Direction up() {
        return pocket.up();
    }

    /** How far up its layer of blocks the top of the water is, or 0 if there is nothing to see. */
    public float surfaceHeight(float partialTick) {
        double now = water(partialTick);
        if (now <= 0 || now >= pocket.size()) {
            return 0;
        }
        float waterLevel = pocket.waterLevel(now);
        // A layer that is exactly full has the surface on top of it, not at the bottom of the next one.
        int layer = Mth.ceil(waterLevel) - 1;
        if (surface == null || layer != surfaceLayer || up() != surfaceUp) {
            surfaceLayer = layer;
            surfaceUp = up();
            List<BlockPos> blocks = new ArrayList<>();
            pocket.forEachInLayer(layer, blocks::add);
            surface = blocks;
            lightUntil = 0;
            nooks = null;
        }
        return waterLevel - layer;
    }

    /** The blocks that the top of the water is in, as of the last call to {@link #surfaceHeight}. */
    public List<BlockPos> surface() {
        return surface == null ? List.of() : surface;
    }

    /** How brightly each block of {@link #surface} is lit, which is only looked up now and then. */
    public int[] light(long time, ToIntFunction<BlockPos> lookUp) {
        if (time >= lightUntil || time < lightUntil - LIGHT_TICKS) {
            lightUntil = time + LIGHT_TICKS;
            light = surface().stream().mapToInt(lookUp).toArray();
        }
        return light;
    }
}
