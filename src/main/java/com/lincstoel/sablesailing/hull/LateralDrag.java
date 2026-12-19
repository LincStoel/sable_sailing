package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SableSailing;
import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.SailingRegistry;
import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.neoforge.event.ForgeSablePrePhysicsTickEvent;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.plot.PlotChunkHolder;
import it.unimi.dsi.fastutil.objects.Reference2BooleanOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ObjectOpenHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * The water's resistance to a ship moving sideways, and how easily it lets one slide lengthwise. Sable's own drag is the same
 * whichever way a ship goes, so without this one goes wherever its sails push it, with or without a keel, and slowly.
 *
 * <p>Works on every ship, going by its shape alone. See {@link Keel} for what counts.
 */
public final class LateralDrag {
    /** How long to let changes add up before surveying a ship again. */
    private static final int SURVEY_DELAY = 20;
    /** Ships moving slower than this, in blocks or radians per second, are as good as still. */
    private static final double STILL = 1e-4;
    /** The slowing down in blocks per second squared below which it isn't worth showing. A bobbing ship does as much. */
    private static final double LEAST_SHOWN = 0.1;

    private static final Map<ServerSubLevel, LateralDrag> SHIPS = new Reference2ObjectOpenHashMap<>();

    private final ServerSubLevel ship;
    private final ServerLevel level;
    private List<Keel.Section> sections = List.of();
    private long lastTick;
    private long surveyAt;
    @Nullable
    private CompletableFuture<List<Keel.Section>> survey;

    private LateralDrag(ServerSubLevel ship) {
        this.ship = ship;
        level = ship.getLevel();
        surveyAt = level.getGameTime();
    }

    // Keeping track of ships

    public static void onPhysicsTick(ForgeSablePrePhysicsTickEvent event) {
        double strength = SailingConfig.LATERAL_DRAG.get();
        double eased = ShipHull.DRAG * (1 - SailingConfig.LENGTHWISE_DRAG.get());
        ServerLevel level = event.getPhysicsSystem().getLevel();
        ServerSubLevelContainer ships = SubLevelContainer.getContainer(level);
        if (strength <= 0 && eased <= 0 || ships == null) {
            return;
        }
        for (ServerSubLevel ship : ships.getAllSubLevels()) {
            if (!ship.isRemoved()) {
                LateralDrag drag = SHIPS.computeIfAbsent(ship, LateralDrag::new);
                drag.update(level.getGameTime());
                drag.push(RigidBodyHandle.of(ship), strength, eased, event.getTimeStep());
            }
        }
    }

    public static void onLevelTick(LevelTickEvent.Post event) {
        if (event.getLevel() instanceof ServerLevel level && !SHIPS.isEmpty()) {
            SHIPS.values().removeIf(drag -> drag.level == level
                    && (drag.ship.isRemoved() || level.getGameTime() - drag.lastTick > 1));
        }
    }

    public static void onServerStopped(ServerStoppedEvent event) {
        SHIPS.clear();
    }

    /** Called for every block that changes anywhere, so it has to be quick to see that there is nothing to do. */
    public static void onBlockChanged(Level level, BlockPos pos, BlockState before, BlockState after) {
        if (!(level instanceof ServerLevel serverLevel) || !serverLevel.getServer().isSameThread() || SHIPS.isEmpty()) {
            return;
        }
        if (Sable.HELPER.getContaining(level, pos) instanceof ServerSubLevel ship) {
            LateralDrag drag = SHIPS.get(ship);
            if (drag != null && isSolid(level, pos, before) != isSolid(level, pos, after)) {
                drag.surveyAt = Math.min(drag.surveyAt, level.getGameTime() + SURVEY_DELAY);
            }
        }
    }

    private static boolean isSolid(Level level, BlockPos pos, BlockState state) {
        return !state.isAir() && !state.getCollisionShape(level, pos).isEmpty();
    }

    // Surveying

    private void update(long now) {
        lastTick = now;
        if (survey != null && survey.isDone()) {
            try {
                sections = survey.join();
            } catch (CompletionException e) {
                SableSailing.LOGGER.error("Could not survey the keel of {}", ship, e);
            }
            survey = null;
        }
        if (survey == null && now >= surveyAt) {
            surveyAt = Long.MAX_VALUE;
            CellBox solid = readShip();
            survey = solid == null ? CompletableFuture.completedFuture(List.of())
                    : CompletableFuture.supplyAsync(() -> Keel.survey(solid), Util.backgroundExecutor());
        }
    }

    /** The blocks of the ship that aren't just air to the water, or null if it is too large. */
    @Nullable
    private CellBox readShip() {
        BoundingBox3ic bounds = ship.getPlot().getBoundingBox();
        long sizeX = bounds.maxX() - bounds.minX() + 3L;
        long sizeY = bounds.maxY() - bounds.minY() + 3L;
        long sizeZ = bounds.maxZ() - bounds.minZ() + 3L;
        if (sizeX * sizeY * sizeZ > SailingConfig.MAX_SHIP_SIZE.get()) {
            return null;
        }
        CellBox solid = new CellBox(bounds.minX() - 1, bounds.minY() - 1, bounds.minZ() - 1, (int) sizeX, (int) sizeY,
                (int) sizeZ);
        Reference2BooleanOpenHashMap<BlockState> known = new Reference2BooleanOpenHashMap<>();
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (PlotChunkHolder holder : ship.getPlot().getLoadedChunks()) {
            LevelChunk chunk = holder.getChunk();
            LevelChunkSection[] chunkSections = chunk.getSections();
            for (int i = 0; i < chunkSections.length; i++) {
                if (!chunkSections[i].hasOnlyAir()) {
                    pos.set(chunk.getPos().getMinBlockX(),
                            SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(i)), chunk.getPos().getMinBlockZ());
                    readSection(chunkSections[i], pos, solid, known);
                }
            }
        }
        return solid;
    }

    private void readSection(LevelChunkSection section, BlockPos corner, CellBox solid,
            Reference2BooleanOpenHashMap<BlockState> known) {
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int x = 0; x < 16; x++) {
            for (int z = 0; z < 16; z++) {
                for (int y = 0; y < 16; y++) {
                    BlockState state = section.getBlockState(x, y, z);
                    if (state.isAir()) {
                        continue;
                    }
                    pos.setWithOffset(corner, x, y, z);
                    if (!known.containsKey(state)) {
                        known.put(state, isSolid(level, pos, state));
                    }
                    if (known.getBoolean(state) && solid.contains(pos.getX(), pos.getY(), pos.getZ())) {
                        solid.set(pos.getX(), pos.getY(), pos.getZ());
                    }
                }
            }
        }
    }

    // Pushing

    /**
     * @param strength the drag on a block's length of keel for each block per second that it moves sideways
     * @param eased how much of Sable's drag on a block to take back off as it moves lengthwise, in the same way, for the
     *              slowest ships. The faster it goes the less that is.
     */
    private void push(RigidBodyHandle body, double strength, double eased, double timeStep) {
        MassData mass = ship.getMassTracker();
        if (sections.isEmpty() || body == null || mass.isInvalid()) {
            return;
        }
        // All in the ship's own space.
        Pose3d pose = ship.logicalPose();
        Vector3d velocity = pose.transformNormalInverse(body.getLinearVelocity(new Vector3d()));
        Vector3d spin = pose.transformNormalInverse(body.getAngularVelocity(new Vector3d()));
        if (velocity.lengthSquared() < STILL * STILL && spin.lengthSquared() < STILL * STILL) {
            return;
        }
        // A new one each time, as the chunk that it remembers may be unloaded.
        Sea sea = new Sea(level);
        Vector3d climb = Sea.climb(pose);
        Vector3d impulse = new Vector3d();
        Vector3d turn = new Vector3d();
        Vector3d center = new Vector3d();
        double total = 0;
        Vector3d slideImpulse = new Vector3d();
        Vector3d slideTurn = new Vector3d();
        double fullDragSpeed = SailingConfig.FULL_DRAG_SPEED.get();
        Vector3d arm = new Vector3d();
        Vector3d point = new Vector3d();
        Vector3d push = new Vector3d();
        Vector3d across = new Vector3d();
        Vector3d along = new Vector3d();
        for (Keel.Section section : sections) {
            pose.transformPosition(point.set(section.x(), section.y(), section.z()));
            // A ship that leans has one side of each layer lower than the other.
            double climbAcross = climb.x * section.acrossX() + climb.z * section.acrossZ();
            double climbAlong = climb.x * section.acrossZ() - climb.z * section.acrossX();
            double reach = (Math.abs(climb.y) + Math.abs(climbAcross) * section.width()
                    + Math.abs(climbAlong) * section.length()) / 2;
            double depth = sea.heightNear(point, reach) - point.y;
            double wet = Math.clamp(depth / (2 * reach) + 0.5, 0, 1);
            if (wet <= 0) {
                continue;
            }
            arm.set(section.x(), section.y(), section.z()).sub(mass.getCenterOfMass());

            double draggedBlocks = 0;
            double draggedOffset = 0;
            if (eased > 0) {
                pose.transformNormal(across.set(section.acrossX(), 0, section.acrossZ()));
                pose.transformNormal(along.set(section.acrossZ(), 0, -section.acrossX()));
                for (Keel.Strip strip : section.strips()) {
                    double wetPart = wetPart(strip, depth, climbAcross, climbAlong);
                    if (wetPart > 0) {
                        double blocks = strip.slide() * Math.max(wetPart - dragless(sea, strip, point, across, along), 0);
                        draggedBlocks += blocks;
                        draggedOffset += blocks * strip.offset();
                    }
                }
            }
            if (draggedBlocks > 0) {
                double offset = draggedOffset / draggedBlocks;
                point.set(arm).add(section.acrossX() * offset, 0, section.acrossZ() * offset);
                spin.cross(point, push).add(velocity);
                double slide = push.x * section.acrossZ() - push.z * section.acrossX();
                double size = eased * Math.max(1 - Math.abs(slide) / fullDragSpeed, 0) * draggedBlocks * slide * timeStep;
                push.set(section.acrossZ() * size, 0, -section.acrossX() * size);
                slideImpulse.add(push);
                slideTurn.add(point.cross(push, push));
            }

            spin.cross(arm, push).add(velocity);
            double slip = push.x * section.acrossX() + push.z * section.acrossZ();
            double size = -strength * section.grip() * wet * slip * timeStep;
            push.set(section.acrossX() * size, 0, section.acrossZ() * size);
            impulse.add(push);
            center.fma(Math.abs(size), arm);
            total += Math.abs(size);
            turn.add(arm.cross(push, push));
        }
        double limit = limit(velocity, spin, impulse, turn, mass);
        impulse.mul(limit);
        turn.mul(limit);
        // Not through the force group, as that would keep ships awake that have all but come to rest. Sable doesn't show its own
        // drag in the diagram, so neither is what is taken off it.
        body.applyLinearAndAngularImpulse(slideImpulse.add(impulse), slideTurn.add(turn), false);
        if (total > 0 && ship.isTrackingIndividualQueuedForces() && impulse.length() > LEAST_SHOWN * mass.getMass() * timeStep) {
            ship.getOrCreateQueuedForceGroup(SailingRegistry.LATERAL_DRAG_FORCE.get())
                    .recordPointForce(center.div(total).add(mass.getCenterOfMass()), impulse);
        }
    }

    /**
     * How much of a strip Sable drags on, from 0 to 1, going by its highest block. It may be more but is never less: taking
     * off more drag than there is would push the ship along. To Sable, a block is as tall as ever when it leans.
     *
     * @param depth how far the middle of the section is below the sea
     */
    private static double wetPart(Keel.Strip strip, double depth, double climbAcross, double climbAlong) {
        double highest = climbAcross * strip.offset() + Math.abs(climbAcross) * strip.reach() + Math.abs(climbAlong) * strip.run();
        return Math.clamp(depth - highest + 0.5, 0, 1);
    }

    /**
     * How much of a strip is in seagrass, coral or anything else under the sea that Sable doesn't drag in, from 0 to 1. Taking
     * off drag there would push the ship along.
     *
     * @param middle where the middle of the strip's section is in the world
     * @param across which way across the section is in the world
     * @param along which way along it is
     */
    private static double dragless(Sea sea, Keel.Strip strip, Vector3d middle, Vector3d across, Vector3d along) {
        double[] blocks = strip.blocks();
        int count = 0;
        for (int i = 0; i < blocks.length; i += 2) {
            double out = blocks[i];
            double on = blocks[i + 1];
            if (sea.isDragless(middle.x + across.x * out + along.x * on, middle.y + across.y * out + along.y * on,
                    middle.z + across.z * out + along.z * on)) {
                count++;
            }
        }
        return (double) count / strip.size();
    }

    /**
     * How much of a push to let through, from 0 to 1. Water can stop a ship from slipping, but never send it back the other
     * way, so this keeps very light ships from shaking themselves to pieces.
     */
    private static double limit(Vector3d velocity, Vector3d spin, Vector3d impulse, Vector3d turn, MassData mass) {
        double slowing = -velocity.dot(impulse) - spin.dot(turn);
        double speeding = impulse.lengthSquared() * mass.getInverseMass()
                + turn.dot(mass.getInverseInertiaTensor().transform(turn, new Vector3d()));
        return speeding > slowing ? Math.max(slowing / speeding, 0) : 1;
    }
}
