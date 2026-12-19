package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * The air inside a ship that has a Bilge Pump. Its pumps keep it going, and it is forgotten once there are none.
 *
 * <p>The whole ship is surveyed at once, shortly after any block changes that could let water in or keep it out. The
 * server's own thread only notes down which blocks are watertight; {@link HullSurvey} does the rest in the background.
 */
public final class ShipHull {
    /** Sable's own lift for a block under water. */
    private static final double LIFT = 10.5;
    /** Sable's own drag on a block under water. */
    static final double DRAG = 1.7;
    /** How long to let changes add up before surveying the ship again. */
    private static final int SURVEY_DELAY = 5;
    private static final int SYNC_TICKS = 10;
    /** How long to wait after a survey has failed. */
    private static final int RETRY_TICKS = 1200;
    /** However many openings are under water, a pocket takes at least this many ticks to fill up. */
    private static final int FASTEST_FLOOD = 100;

    /** How long the pumps count as at work after last drawing water, so that they don't stutter as a ship bobs about. */
    private static final int DRAIN_LINGER = 10;

    private static int lastShape;
    private static final Map<ServerSubLevel, ShipHull> HULLS = new Reference2ObjectOpenHashMap<>();

    enum Status {
        NOT_ON_SHIP, SURVEYING, TOO_LARGE, READY
    }

    private final ServerSubLevel ship;
    private final ServerLevel level;
    private final Watertight watertight;
    private List<AirPocket> pockets;
    /** One for each of the pockets. */
    private List<DryRegion> regions = new ArrayList<>();
    private Status status = Status.SURVEYING;
    /** The pump that updates the hull and tells players about it. */
    private BilgePumpBlockEntity lead;
    private long lastTick;
    /** How much water the pumps can draw this tick, in blocks. */
    private double pumping;
    /** Goes up whenever players need telling about the pockets again. */
    private int revision;
    /** A number that no other set of pockets has had, on this ship or any other. */
    private int shape = ++lastShape;
    private boolean unsynced;
    private long drainedAt = -DRAIN_LINGER - 1;
    /** How fast the water in the whole ship is rising, in blocks per second. */
    private double flow;
    /** How much there was when that was last worked out, and in which set of pockets. */
    private double measuredWater;
    private int measuredShape;

    private long surveyAt;
    @Nullable
    private CompletableFuture<HullSurvey.Result> survey;
    /** The pockets that the running survey started from. */
    private List<AirPocket> surveyed = List.of();
    /** The sea as it was when the running survey started. */
    private Sea.Around sea;
    /** Everywhere the sea could get to as of the last survey. Null before the first. */
    @Nullable
    private CellBox outside;

    private ShipHull(ServerSubLevel ship, BilgePumpBlockEntity lead) {
        this.ship = ship;
        this.lead = lead;
        level = ship.getLevel();
        watertight = new Watertight(level);
        pockets = lead.rememberedPockets(ship);
        pockets.forEach(pocket -> regions.add(new DryRegion(pocket)));
        lastTick = level.getGameTime() - 1;
        surveyAt = lastTick;
    }

    /** Called by each of the ship's pumps every tick. */
    static ShipHull tick(ServerSubLevel ship, BilgePumpBlockEntity pump) {
        ShipHull hull = HULLS.get(ship);
        if (hull == null) {
            hull = new ShipHull(ship, pump);
            HULLS.put(ship, hull);
        }
        long now = hull.level.getGameTime();
        if (now != hull.lastTick) {
            hull.lastTick = now;
            hull.lead = pump;
            hull.update(now);
            hull.pumping = 0;
        }
        hull.pumping += pump.drawPerTick();
        return hull;
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && !HULLS.isEmpty()) {
            HULLS.values().removeIf(hull -> {
                boolean gone = hull.level == level
                        && (hull.ship.isRemoved() || level.getGameTime() - hull.lastTick > 1);
                if (gone) {
                    hull.regions.forEach(region -> region.remove(level));
                }
                return gone;
            });
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        HULLS.clear();
    }

    /** Called for every block that changes anywhere, so it has to be quick to see that there is nothing to do. */
    public static void onBlockChanged(Level level, BlockPos pos, BlockState before, BlockState after) {
        if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread() || HULLS.isEmpty()) {
            return;
        }
        if (Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel ship) {
            ShipHull hull = HULLS.get(ship);
            if (hull != null && (!hull.watertight.isAlike(before, after, pos)
                    || before.getFluidState().isEmpty() != after.getFluidState().isEmpty())) {
                hull.surveyAt = Math.min(hull.surveyAt, level.getGameTime() + SURVEY_DELAY);
            }
        }
    }

    /** The water at some place in the world, or null if it is dry or not in a hull. */
    @Nullable
    static HullWater waterAt(Level level, Vec3 pos) {
        for (ShipHull hull : HULLS.values()) {
            Vector3dc at = hull.level == level ? HullWater.onShip(hull.ship, hull.ship.lastPose(), pos) : null;
            if (at == null) {
                continue;
            }
            for (AirPocket pocket : hull.pockets) {
                double depth = pocket.depthAt(level, at, pocket.water());
                if (depth > 0) {
                    return new HullWater(hull.ship, depth);
                }
            }
        }
        return null;
    }

    ServerSubLevel ship() {
        return ship;
    }

    boolean isLead(BilgePumpBlockEntity pump) {
        return lead == pump;
    }

    Status status() {
        return status;
    }

    List<AirPocket> pockets() {
        return pockets;
    }

    int revision() {
        return revision;
    }

    int shape() {
        return shape;
    }

    /** How fast the water in the whole ship is rising, in blocks per second, or less than 0 if it is going down. */
    double flow() {
        return flow;
    }

    /** Whether the pumps have any water to draw. */
    boolean isDraining() {
        return level.getGameTime() - drainedAt <= DRAIN_LINGER;
    }

    /** Called whenever there are other pockets than before, or none. */
    private void reshape() {
        shape = ++lastShape;
        revision++;
    }

    private void update(long now) {
        if (survey != null && survey.isDone()) {
            finishSurvey(now);
        }
        if (survey == null && now >= surveyAt) {
            startSurvey();
        }
        Pose3d pose = ship.logicalPose();
        SailingConfig.Flooding flooding = SailingConfig.FLOODING.get();
        double power = pumping;
        List<AirPocket> lost = new ArrayList<>();
        for (int i = 0; i < pockets.size(); i++) {
            AirPocket pocket = pockets.get(i);
            double waterBefore = pocket.water();
            Direction upBefore = pocket.up();
            pocket.feelSea(level, pose);
            if (flooding == SailingConfig.Flooding.OFF) {
                pocket.setWater(0);
            } else {
                boolean instant = flooding == SailingConfig.Flooding.INSTANT;
                double inflow = instant || pocket.water() < pocket.submerged()
                        ? pocket.countWetOpenings(level, pose) * SailingConfig.FLOOD_RATE.get() / 20 : 0;
                double powerLeft = instant ? flip(pocket, inflow, power)
                        : flood(pocket, inflow, power, lost);
                if (powerLeft < power || pocket.water() < waterBefore) {
                    drainedAt = now;
                }
                power = powerLeft;
            }
            regions.get(i).update(level, pocket.water());
            unsynced |= pocket.water() != waterBefore || pocket.up() != upBefore && pocket.water() > 0;
        }
        if (!lost.isEmpty()) {
            forget(lost, now);
        }
        if (now % SYNC_TICKS == 0) {
            measureFlow(flooding);
            if (unsynced) {
                unsynced = false;
                revision++;
            }
        }
    }

    private void measureFlow(SailingConfig.Flooding flooding) {
        double water = pockets.stream().mapToDouble(AirPocket::water).sum();
        double flowBefore = flow;
        // Water that comes or goes along with a pocket hasn't flowed anywhere, and nor has any that does so all at once.
        flow = flooding == SailingConfig.Flooding.GRADUAL && measuredShape == shape
                ? (water - measuredWater) * 20 / SYNC_TICKS : 0;
        measuredWater = water;
        measuredShape = shape;
        unsynced |= flow != flowBefore;
    }

    /**
     * Lets water in and pumps it out a bit at a time.
     *
     * @return how much the pumps can still draw this tick
     */
    private static double flood(AirPocket pocket, double inflow, double power, List<AirPocket> lost) {
        double room = pocket.submerged() - pocket.water();
        if (room > 0) {
            pocket.setWater(pocket.water() + Math.min(room, Math.min(inflow, (double) pocket.size() / FASTEST_FLOOD)));
        }
        double drained = Math.min(power, pocket.water());
        pocket.setWater(pocket.water() - drained);
        if (pocket.isBreached() && pocket.isFlooded()) {
            lost.add(pocket);
        }
        return power - drained;
    }

    /**
     * The same all at once: the pocket is either dry or as full as the sea outside can make it. It is never lost, so that
     * a faster pump can still dry it out.
     */
    private static double flip(AirPocket pocket, double inflow, double power) {
        if (inflow > power) {
            // Not for every last drop, or a ship that is settling would have players told about it all the while.
            if (pocket.submerged() - pocket.water() > 0.5) {
                pocket.setWater(pocket.submerged());
            }
            // The pumps leave this one be, and see to the others.
            return power;
        }
        if (power > 0) {
            pocket.setWater(0);
        }
        return power - inflow;
    }

    /** Once a hull has filled up through a hole, what is left of it is whatever the next survey makes of it. */
    private void forget(List<AirPocket> lost, long now) {
        List<AirPocket> left = new ArrayList<>(pockets);
        if (outside != null) {
            // A copy, as a survey may be reading the old one.
            outside = new CellBox(outside.minX, outside.minY, outside.minZ, outside.sizeX, outside.sizeY, outside.sizeZ,
                    (BitSet) outside.cells.clone());
        }
        for (AirPocket pocket : lost) {
            if (outside != null) {
                outside.add(pocket.space());
            }
            int index = left.indexOf(pocket);
            left.remove(index);
            regions.remove(index).remove(level);
        }
        pockets = left;
        surveyAt = now;
        reshape();
    }

    /** Pushes the ship up by the weight of the sea that its air keeps out. */
    void pushUp(RigidBodyHandle body, double timeStep) {
        if (pockets.isEmpty()) {
            return;
        }
        Pose3d pose = ship.logicalPose();
        Vector3d up = pose.transformNormalInverse(new Vector3d(0, 1, 0));
        Vector3d velocity = body.getLinearVelocity(new Vector3d());
        Vector3d spin = body.getAngularVelocity(new Vector3d());
        double lift = LIFT * SailingConfig.HULL_LIFT.get();
        double mass = ship.getMassTracker().getMass();
        for (AirPocket pocket : pockets) {
            Vector3d center = new Vector3d();
            double air = pocket.displace(pose, center) - pocket.water();
            if (air <= 0) {
                continue;
            }
            Vector3d arm = pose.transformNormal(new Vector3d(center).sub(ship.getMassTracker().getCenterOfMass()));
            double rising = velocity.y + spin.cross(arm, new Vector3d()).y;
            // Without drag a light hull would bob about for ever. It may slow the ship down, but never turn it round.
            double drag = Math.min(DRAG * air * timeStep, mass / 2) * rising;
            ship.getOrCreateQueuedForceGroup(SailingRegistry.AIR_POCKET_FORCE.get())
                    .applyAndRecordPointForce(center, new Vector3d(up).mul(lift * air * timeStep - drag));
        }
    }

    // Surveying

    private void startSurvey() {
        surveyAt = Long.MAX_VALUE;
        BoundingBox3ic bounds = ship.getPlot().getBoundingBox();
        // A block to spare all the way round, for the sea.
        long sizeX = bounds.maxX() - bounds.minX() + 3L;
        long sizeY = bounds.maxY() - bounds.minY() + 3L;
        long sizeZ = bounds.maxZ() - bounds.minZ() + 3L;
        if (sizeX * sizeY * sizeZ > SailingConfig.MAX_SHIP_SIZE.get()) {
            regions.forEach(region -> region.remove(level));
            regions = new ArrayList<>();
            pockets = new ArrayList<>();
            status = Status.TOO_LARGE;
            outside = null;
            reshape();
            return;
        }
        HullShape shape = new HullShape(new CellBox(bounds.minX() - 1, bounds.minY() - 1, bounds.minZ() - 1,
                (int) sizeX, (int) sizeY, (int) sizeZ));
        for (PlotChunkHolder holder : ship.getPlot().getLoadedChunks()) {
            readChunk(holder.getChunk(), shape);
        }
        surveyed = pockets;
        // The first survey decides whether a new ship starts out dry, right next to the sea, so that one looks closely.
        sea = new Sea.Around(level, ship.logicalPose(), shape.solid, outside == null ? 1 : Sea.TILE);
        List<CellBox> before = pockets.stream().map(AirPocket::space).toList();
        CellBox outsideBefore = outside;
        survey = CompletableFuture.supplyAsync(() -> HullSurvey.survey(shape, before, outsideBefore),
                Util.backgroundExecutor());
    }

    private void readChunk(LevelChunk chunk, HullShape shape) {
        CellBox box = shape.solid;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        int west = chunk.getPos().getMinBlockX();
        int north = chunk.getPos().getMinBlockZ();
        LevelChunkSection[] sections = chunk.getSections();
        for (int i = 0; i < sections.length; i++) {
            LevelChunkSection section = sections[i];
            if (section.hasOnlyAir()) {
                continue;
            }
            int bottom = SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i));
            for (int x = 0; x < 16; x++) {
                for (int z = 0; z < 16; z++) {
                    for (int y = 0; y < 16; y++) {
                        BlockState state = section.getBlockState(x, y, z);
                        int axes = watertight.closedAxes(state, pos.set(west + x, bottom + y, north + z));
                        int quarters = watertight.filledQuarters(state, pos);
                        boolean fluid = !state.getFluidState().isEmpty();
                        if (axes == 0 && quarters == 0 && !fluid || !box.contains(pos.getX(), pos.getY(), pos.getZ())) {
                            continue;
                        }
                        int cell = box.index(pos.getX(), pos.getY(), pos.getZ());
                        shape.close(cell, axes);
                        shape.fill(cell, quarters);
                        if (fluid) {
                            shape.fluid.set(cell);
                        } else if (axes != 0 && watertight.isSeeThrough(state, pos)) {
                            shape.seeThrough.set(cell);
                        }
                    }
                }
            }
        }
    }

    private void finishSurvey(long now) {
        HullSurvey.Result result;
        try {
            result = survey.join();
        } catch (CompletionException e) {
            // Better to go on with the pockets there are than to sink the ship.
            SableSailing.LOGGER.error("Could not survey the hull of {}", ship, e);
            surveyAt = Math.min(surveyAt, now + RETRY_TICKS);
            return;
        } finally {
            survey = null;
        }
        if (surveyed != pockets) {
            // A pocket was lost in the meantime, so this no longer follows on from how things are.
            surveyAt = now;
            return;
        }
        outside = result.outside();
        List<AirPocket> newPockets = new ArrayList<>();
        List<DryRegion> newRegions = new ArrayList<>();
        for (HullSurvey.Found space : result.pockets()) {
            int same = -1;
            for (int i = 0; i < pockets.size(); i++) {
                if (pockets.get(i).isSame(space)) {
                    same = i;
                }
            }
            if (same >= 0) {
                newPockets.add(pockets.get(same));
                newRegions.add(regions.get(same));
            } else {
                AirPocket pocket = new AirPocket(space);
                pocket.setWater(waterIn(space));
                newPockets.add(pocket);
                newRegions.add(new DryRegion(pocket));
            }
        }
        for (DryRegion old : regions) {
            if (!newRegions.contains(old)) {
                old.remove(level);
            }
        }
        if (!newPockets.equals(pockets)) {
            reshape();
        }
        pockets = newPockets;
        regions = newRegions;
        status = Status.READY;
    }

    /**
     * A pocket keeps whatever water lay in its part of the old ones, so that what is below a hatch stays there when it is
     * shut, and whatever of the sea it has shut in. That goes by how things were when the survey started: the sea soon
     * closes in where a ship has just been launched from.
     */
    private double waterIn(HullSurvey.Found space) {
        double water = 0;
        for (AirPocket old : pockets) {
            water += old.waterIn(space.space());
        }
        return water + sea.countSubmerged(space.space(), space.fromSea());
    }
}
