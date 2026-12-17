package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * One space inside a ship's hull, and the water that has got into it.
 *
 * <p>Its shape is fixed; a changed hull gets new pockets. All positions are the ship's own.
 */
public final class AirPocket {
    /** The most openings to look for water at in a tick. If more are low enough, it is an evenly spread sample of those. */
    private static final int OPENING_SAMPLES = 64;
    /** How far the ship has to turn past the halfway point before the water settles on another side. */
    private static final double SETTLE_MARGIN = 0.1;

    /** Everything that water could fill, including what already holds a fluid of the ship's own. */
    private final CellBox space;
    private final BitSet fluid;
    /** The rest of the space. All the numbers here are about this. */
    private final CellBox air;
    private final BitSet shell;
    private int[] openings;
    private final boolean breached;
    private final int size;
    /** In blocks. */
    private double water;
    /** The way up for the water inside: whichever of the ship's own directions is nearest to it. */
    private Direction up = Direction.UP;

    /** Stretches of air from bottom to top, as x, z, bottom and height from the box's corner, sorted by tile. */
    private final int[] runs;
    /** Where in {@link #runs} each tile starts, and after the last, where it ends. */
    private final int[] tileStarts;
    /** The height of the sea at each tile, or negative infinity where there is none. */
    private final double[] seaLevels;
    private double highestSea = Double.NEGATIVE_INFINITY;
    /** How much of the pocket is below the sea outside, as of the last tick. */
    private double submerged;

    /** How many blocks of air are in each layer, going {@link #up}. */
    private int[] layers;

    AirPocket(HullSurvey.Found found) {
        this(found.space(), found.fluid(), found.shell(), found.openings(), found.breached());
    }

    private AirPocket(CellBox space, BitSet fluid, BitSet shell, int[] openings, boolean breached) {
        this.space = space;
        this.fluid = fluid;
        BitSet dry = (BitSet) space.cells.clone();
        dry.andNot(fluid);
        air = new CellBox(space.minX, space.minY, space.minZ, space.sizeX, space.sizeY, space.sizeZ, dry);
        this.shell = shell;
        this.openings = openings;
        this.breached = breached;
        size = air.cells.cardinality();
        IntArrayList runs = new IntArrayList();
        IntArrayList starts = new IntArrayList();
        for (int tileX = 0; tileX < space.sizeX; tileX += Sea.TILE) {
            for (int tileZ = 0; tileZ < space.sizeZ; tileZ += Sea.TILE) {
                starts.add(runs.size());
                for (int x = tileX; x < Math.min(tileX + Sea.TILE, space.sizeX); x++) {
                    for (int z = tileZ; z < Math.min(tileZ + Sea.TILE, space.sizeZ); z++) {
                        addRuns(runs, x, z);
                    }
                }
            }
        }
        starts.add(runs.size());
        this.runs = runs.toIntArray();
        tileStarts = starts.toIntArray();
        seaLevels = new double[tileStarts.length - 1];
        Arrays.fill(seaLevels, Double.NEGATIVE_INFINITY);
        countLayers();
    }

    private void addRuns(IntArrayList runs, int x, int z) {
        int column = (x * space.sizeZ + z) * space.sizeY;
        int top = column + space.sizeY;
        for (int from = air.cells.nextSetBit(column); from >= 0 && from < top; ) {
            int to = Math.min(air.cells.nextClearBit(from), top);
            runs.add(x);
            runs.add(z);
            runs.add(from - column);
            runs.add(to - from);
            from = air.cells.nextSetBit(to);
        }
    }

    CellBox space() {
        return space;
    }

    boolean isSame(HullSurvey.Found found) {
        return breached == found.breached() && space.equals(found.space()) && fluid.equals(found.fluid())
                && shell.equals(found.shell()) && Arrays.equals(openings, found.openings());
    }

    /** Whether it is the same space, however much water there is in it. */
    boolean isSameSpace(AirPocket other) {
        return space.equals(other.space) && fluid.equals(other.fluid) && shell.equals(other.shell);
    }

    /** Takes over the water of another pocket that is the same space, and its openings. */
    void update(AirPocket other) {
        openings = other.openings;
        update(other.water, other.up);
    }

    void update(double water, Direction up) {
        setWater(water);
        if (this.up != up) {
            this.up = up;
            countLayers();
        }
    }

    public int size() {
        return size;
    }

    public double water() {
        return water;
    }

    void setWater(double water) {
        this.water = Mth.clamp(water, 0, size);
    }

    /** How much of the pocket is below the sea outside. */
    double submerged() {
        return submerged;
    }

    /** Whether there is any way in from outside, even if it is above the sea. */
    boolean isOpen() {
        return openings.length > 0;
    }

    /** The middle of each opening, as x, y and z in half blocks from the corner of {@link #space}. */
    int[] openings() {
        return openings;
    }

    boolean isBreached() {
        return breached;
    }

    /** Whether most of it is under the sea, and as full of water as that can make it. */
    boolean isFlooded() {
        return submerged > size / 2.0 && water >= submerged - 0.5;
    }

    // The sea outside

    private Vector3d corner(Pose3dc pose) {
        return pose.transformPosition(new Vector3d(space.minX, space.minY, space.minZ));
    }

    /** Looks up the height of the sea around the pocket, and which side of it the water inside lies on. */
    void feelSea(ServerLevel level, Pose3dc pose) {
        Vector3d climb = Sea.climb(pose);
        Sea sea = new Sea(level);
        int tile = 0;
        for (int tileX = 0; tileX < space.sizeX; tileX += Sea.TILE) {
            for (int tileZ = 0; tileZ < space.sizeZ; tileZ += Sea.TILE) {
                if (tileStarts[tile] < tileStarts[tile + 1]) {
                    seaLevels[tile] = sea.heightAt(pose, climb, space, tileX, tileZ, Sea.TILE);
                }
                tile++;
            }
        }
        highestSea = Arrays.stream(seaLevels).max().orElse(Double.NEGATIVE_INFINITY);
        submerged = displace(pose, new Vector3d());
        settle(climb);
    }

    /**
     * How much of the pocket is under the sea, ignoring any water inside.
     *
     * @param center set to the middle of that part, if there is any
     */
    double displace(Pose3dc pose, Vector3d center) {
        Vector3d climb = Sea.climb(pose);
        double cornerHeight = corner(pose).y;
        double volume = 0;
        double sumX = 0;
        double sumY = 0;
        double sumZ = 0;
        for (int tile = 0; tile < seaLevels.length; tile++) {
            double seaLevel = seaLevels[tile] - cornerHeight;
            if (seaLevel == Double.NEGATIVE_INFINITY) {
                continue;
            }
            for (int i = tileStarts[tile]; i < tileStarts[tile + 1]; i += 4) {
                double x = runs[i] + 0.5;
                double z = runs[i + 1] + 0.5;
                int bottom = runs[i + 2];
                int height = runs[i + 3];
                double depth = seaLevel - climb.x * x - climb.z * z - climb.y * bottom;
                double wet;
                double y;
                if (Math.abs(climb.y) < 0.05) {
                    // Lying on its side, so a whole column goes under at about the same time.
                    wet = Mth.clamp(depth + 0.5, 0, 1) * height;
                    y = bottom + height / 2.0;
                } else if (climb.y > 0) {
                    wet = Mth.clamp(depth / climb.y, 0, height);
                    y = bottom + wet / 2;
                } else {
                    wet = Mth.clamp((depth - climb.y * height) / -climb.y, 0, height);
                    y = bottom + height - wet / 2;
                }
                volume += wet;
                sumX += wet * x;
                sumY += wet * y;
                sumZ += wet * z;
            }
        }
        if (volume > 0) {
            center.set(space.minX + sumX / volume, space.minY + sumY / volume, space.minZ + sumZ / volume);
        }
        return volume;
    }

    /** Roughly how many of the pocket's openings are under water, whichever way the ship is lying. */
    double countWetOpenings(ServerLevel level, Pose3dc pose) {
        if (submerged <= 0) {
            return 0;
        }
        // Most are usually along the rim, high and dry. One hole in the keel mustn't get lost among them.
        Vector3d climb = Sea.climb(pose);
        double depth = highestSea - corner(pose).y;
        IntArrayList low = new IntArrayList();
        for (int i = 0; i < openings.length; i += 3) {
            if ((climb.x * openings[i] + climb.y * openings[i + 1] + climb.z * openings[i + 2]) / 2 < depth) {
                low.add(i);
            }
        }
        int count = low.size();
        if (count == 0) {
            return 0;
        }
        Sea sea = new Sea(level);
        int samples = Math.min(count, OPENING_SAMPLES);
        int wet = 0;
        Vector3d point = new Vector3d();
        for (int i = 0; i < samples; i++) {
            int opening = low.getInt((int) ((long) i * count / samples));
            pose.transformPosition(point.set(space.minX + openings[opening] / 2.0, space.minY + openings[opening + 1] / 2.0,
                    space.minZ + openings[opening + 2] / 2.0));
            if (sea.covers(point)) {
                wet++;
            }
        }
        return (double) wet * count / samples;
    }

    // The water inside

    /** Turns the water inside to lie on the lowest side of the ship. */
    private void settle(Vector3d climb) {
        Direction lowest = Direction.getNearest(climb.x, climb.y, climb.z);
        if (lowest != up && climb.dot(lowest.getStepX(), lowest.getStepY(), lowest.getStepZ())
                > climb.dot(up.getStepX(), up.getStepY(), up.getStepZ()) + SETTLE_MARGIN) {
            up = lowest;
            countLayers();
        }
    }

    private int sizeAlong(Axis axis) {
        return axis.choose(space.sizeX, space.sizeY, space.sizeZ);
    }

    /** Which layer a block is in, counting up from the side the water lies on. */
    private int layerOf(int cell) {
        Axis axis = up.getAxis();
        int along = axis.choose(space.x(cell) - space.minX, space.y(cell) - space.minY, space.z(cell) - space.minZ);
        return up.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along : sizeAlong(axis) - 1 - along;
    }

    private void countLayers() {
        layers = new int[sizeAlong(up.getAxis())];
        for (int cell = air.cells.nextSetBit(0); cell >= 0; cell = air.cells.nextSetBit(cell + 1)) {
            layers[layerOf(cell)]++;
        }
    }

    Direction up() {
        return up;
    }

    /** How deep the water inside is, in layers of the pocket's box. */
    float waterLevel(double water) {
        if (water <= 0) {
            return 0;
        }
        double left = water;
        for (int layer = 0; layer < layers.length; layer++) {
            if (left <= layers[layer]) {
                return (float) (layer + left / layers[layer]);
            }
            left -= layers[layer];
        }
        return layers.length;
    }

    /** How many blocks the top of the water is in, or would be in with a little more. */
    int surfaceSize(double water) {
        double left = water;
        for (int size : layers) {
            if (left < size) {
                return size;
            }
            left -= size;
        }
        return 1;
    }

    /** How much water it takes for {@link #waterLevel} to be this. */
    double waterUpTo(double level) {
        double volume = 0;
        for (int layer = 0; layer < Math.min(level, layers.length); layer++) {
            volume += layers[layer] * Math.min(level - layer, 1);
        }
        return volume;
    }

    /** How deep a block is in water of some level: 0 if it is dry, and 1 or more if it is full. */
    double depthAt(BlockPos pos, double level) {
        return level - layerOf(space.index(pos.getX(), pos.getY(), pos.getZ()));
    }

    /**
     * How far below the top of some amount of water inside a point is, or 0 if it is dry or not in the pocket. It also counts
     * as in there if it is in front of a shut door, on a slab in the floor or the like.
     */
    double depthAt(BlockGetter level, Vector3dc pos, double water) {
        if (water <= 0 || !reaches(level, pos)) {
            return 0;
        }
        Axis axis = up.getAxis();
        double along = axis.choose(pos.x() - space.minX, pos.y() - space.minY, pos.z() - space.minZ);
        double height = up.getAxisDirection() == Direction.AxisDirection.POSITIVE ? along : sizeAlong(axis) - along;
        return Math.max(0, waterLevel(water) - height);
    }

    /** Whether water in the pocket would get to a point if it were deep enough. */
    private boolean reaches(BlockGetter level, Vector3dc pos) {
        BlockPos block = BlockPos.containing(pos.x(), pos.y(), pos.z());
        if (air.get(block.getX(), block.getY(), block.getZ())) {
            return true;
        }
        if (isShell(block)) {
            for (Direction way : Direction.values()) {
                BlockPos next = block.relative(way);
                // Air stays trapped in any room there is above the pocket.
                if (way != up.getOpposite() && air.get(next.getX(), next.getY(), next.getZ())
                        && Nooks.isOpen(level, block, pos, way)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether a block is one around the air that the sea has to be kept out of as well. */
    boolean isShell(BlockPos pos) {
        return space.contains(pos.getX(), pos.getY(), pos.getZ())
                && shell.get(space.index(pos.getX(), pos.getY(), pos.getZ()));
    }

    /** The blocks that hold air or water that has got in, but not a fluid of the ship's own. */
    CellBox air() {
        return air;
    }

    double waterIn(CellBox part) {
        return waterIn(part, water);
    }

    /** How much of some amount of water inside would lie in some part of the ship. */
    double waterIn(CellBox part, double water) {
        if (water <= 0) {
            return 0;
        }
        float level = waterLevel(water);
        double found = 0;
        for (int cell = part.cells.nextSetBit(0); cell >= 0; cell = part.cells.nextSetBit(cell + 1)) {
            int x = part.x(cell);
            int y = part.y(cell);
            int z = part.z(cell);
            if (air.get(x, y, z)) {
                found += Mth.clamp(level - layerOf(air.index(x, y, z)), 0, 1);
            }
        }
        return found;
    }

    /** The blocks of one layer. */
    void forEachInLayer(int layer, Consumer<BlockPos> action) {
        for (int cell = air.cells.nextSetBit(0); cell >= 0; cell = air.cells.nextSetBit(cell + 1)) {
            if (layerOf(cell) == layer) {
                action.accept(new BlockPos(space.x(cell), space.y(cell), space.z(cell)));
            }
        }
    }

    /** The space that the sea is to be kept out of, for Sable: everything above the layers that are full of water. */
    @Nullable
    BoundedBitVolume3i dryVolume(int floodedLayers) {
        BoundedBitVolume3i volume = new BoundedBitVolume3i(space.minX, space.minY, space.minZ,
                space.minX + space.sizeX - 1, space.minY + space.sizeY - 1, space.minZ + space.sizeZ - 1);
        boolean[] any = {false};
        forEachDry(floodedLayers, cell -> {
            volume.setOccupied(space.x(cell), space.y(cell), space.z(cell), true);
            any[0] = true;
        });
        return any[0] ? volume : null;
    }

    /** The blocks of {@link #dryVolume}. */
    void addDryBlocks(int floodedLayers, CellBox blocks) {
        forEachDry(floodedLayers, cell -> blocks.set(space.x(cell), space.y(cell), space.z(cell)));
    }

    private void forEachDry(int floodedLayers, IntConsumer action) {
        for (BitSet part : new BitSet[]{air.cells, shell}) {
            for (int cell = part.nextSetBit(0); cell >= 0; cell = part.nextSetBit(cell + 1)) {
                if (floodedLayers == 0 || layerOf(cell) >= floodedLayers) {
                    action.accept(cell);
                }
            }
        }
    }

    // Saving

    /** Writes the pocket down by where it is from {@code origin}, as Sable moves ships' blocks when it loads them. */
    CompoundTag write(BlockPos origin) {
        CompoundTag tag = new CompoundTag();
        tag.putIntArray("Box", new int[]{space.minX - origin.getX(), space.minY - origin.getY(), space.minZ - origin.getZ(),
                space.sizeX, space.sizeY, space.sizeZ});
        tag.putLongArray("Space", space.cells.toLongArray());
        tag.putLongArray("Fluid", fluid.toLongArray());
        tag.putLongArray("Shell", shell.toLongArray());
        int[] packed = new int[openings.length / 3];
        for (int i = 0; i < packed.length; i++) {
            packed[i] = (openings[3 * i] * (2 * space.sizeZ + 1) + openings[3 * i + 2]) * (2 * space.sizeY + 1)
                    + openings[3 * i + 1];
        }
        tag.putIntArray("Openings", packed);
        return writeWater(tag);
    }

    /** Writes down just the part that changes. */
    CompoundTag writeWater(CompoundTag tag) {
        tag.putDouble("Water", water);
        tag.putByte("Up", (byte) up.get3DDataValue());
        return tag;
    }

    /** Null if what was written makes no sense. */
    @Nullable
    static AirPocket read(CompoundTag tag, BlockPos origin) {
        int[] box = tag.getIntArray("Box");
        BitSet space = BitSet.valueOf(tag.getLongArray("Space"));
        BitSet fluid = BitSet.valueOf(tag.getLongArray("Fluid"));
        BitSet shell = BitSet.valueOf(tag.getLongArray("Shell"));
        if (box.length != 6 || box[3] <= 0 || box[4] <= 0 || box[5] <= 0 || space.isEmpty()
                || Math.max(space.length(), Math.max(fluid.length(), shell.length())) > (long) box[3] * box[4] * box[5]) {
            return null;
        }
        int[] packed = tag.getIntArray("Openings");
        int[] openings = new int[packed.length * 3];
        for (int i = 0; i < packed.length; i++) {
            int column = packed[i] / (2 * box[4] + 1);
            openings[3 * i] = column / (2 * box[5] + 1);
            openings[3 * i + 1] = packed[i] % (2 * box[4] + 1);
            openings[3 * i + 2] = column % (2 * box[5] + 1);
        }
        AirPocket pocket = new AirPocket(new CellBox(box[0] + origin.getX(), box[1] + origin.getY(),
                box[2] + origin.getZ(), box[3], box[4], box[5], space), fluid, shell, openings, false);
        pocket.up = Direction.from3DDataValue(tag.getByte("Up"));
        pocket.countLayers();
        pocket.setWater(tag.getDouble("Water"));
        return pocket;
    }
}
