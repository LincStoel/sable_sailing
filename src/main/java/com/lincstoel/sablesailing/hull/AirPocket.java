package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.util.BoundedBitVolume3i;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.function.Consumer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * One space inside a ship's hull, and the water that has got into it.
 *
 * <p>Its shape is fixed; a changed hull gets new pockets. All positions are the ship's own.
 */
public final class AirPocket {
    /** The sea's height is looked up once for every square of this many columns. */
    private static final int TILE = 4;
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
    private final int[] openings;
    private final boolean breached;
    /** Whether it has any openings. Clients are told that much, but not where they are. */
    private boolean open;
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
        open = openings.length > 0;
        size = air.cells.cardinality();
        IntArrayList runs = new IntArrayList();
        IntArrayList starts = new IntArrayList();
        for (int tileX = 0; tileX < space.sizeX; tileX += TILE) {
            for (int tileZ = 0; tileZ < space.sizeZ; tileZ += TILE) {
                starts.add(runs.size());
                for (int x = tileX; x < Math.min(tileX + TILE, space.sizeX); x++) {
                    for (int z = tileZ; z < Math.min(tileZ + TILE, space.sizeZ); z++) {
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

    /** Takes over the water of another pocket that is the same space, and whether it is open. */
    void update(AirPocket other) {
        water = other.water;
        open = other.open;
        if (up != other.up) {
            up = other.up;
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
        return open;
    }

    boolean isBreached() {
        return breached;
    }

    boolean isFlooded() {
        return submerged > 0 && water >= submerged - 0.5;
    }

    // The sea outside

    /** How high the ship's own axes climb in the world, each over one block. */
    private static Vector3d climb(Pose3dc pose) {
        return new Vector3d(pose.transformNormal(new Vector3d(1, 0, 0)).y, pose.transformNormal(new Vector3d(0, 1, 0)).y,
                pose.transformNormal(new Vector3d(0, 0, 1)).y);
    }

    private Vector3d corner(Pose3dc pose) {
        return pose.transformPosition(new Vector3d(space.minX, space.minY, space.minZ));
    }

    /** Looks up the height of the sea around the pocket, and which side of it the water inside lies on. */
    void feelSea(ServerLevel level, Pose3dc pose) {
        Vector3d climb = climb(pose);
        Sea sea = new Sea(level);
        double reach = (Math.abs(climb.x) * TILE + Math.abs(climb.y) * space.sizeY + Math.abs(climb.z) * TILE) / 2;
        Vector3d middle = new Vector3d();
        int tile = 0;
        for (int tileX = 0; tileX < space.sizeX; tileX += TILE) {
            for (int tileZ = 0; tileZ < space.sizeZ; tileZ += TILE) {
                if (tileStarts[tile] < tileStarts[tile + 1]) {
                    pose.transformPosition(middle.set(space.minX + Math.min(tileX + TILE / 2.0, space.sizeX - 1),
                            space.minY + space.sizeY / 2.0, space.minZ + Math.min(tileZ + TILE / 2.0, space.sizeZ - 1)));
                    seaLevels[tile] = sea.height(Mth.floor(middle.x), Mth.floor(middle.z), middle.y - reach, middle.y + reach);
                }
                tile++;
            }
        }
        highestSea = Arrays.stream(seaLevels).max().orElse(Double.NEGATIVE_INFINITY);
        submerged = displace(pose, middle);
        settle(climb);
    }

    /**
     * How much of the pocket is under the sea, ignoring any water inside.
     *
     * @param center set to the middle of that part, if there is any
     */
    double displace(Pose3dc pose, Vector3d center) {
        Vector3d climb = climb(pose);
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

    /** How many of these blocks of the pocket are below the sea. */
    int countSubmerged(Pose3dc pose, IntList cells) {
        Vector3d climb = climb(pose);
        double cornerHeight = corner(pose).y;
        int tilesZ = (space.sizeZ + TILE - 1) / TILE;
        int count = 0;
        for (int cell : cells) {
            int x = space.x(cell) - space.minX;
            int y = space.y(cell) - space.minY;
            int z = space.z(cell) - space.minZ;
            double height = cornerHeight + climb.x * (x + 0.5) + climb.y * (y + 0.5) + climb.z * (z + 0.5);
            if (height < seaLevels[x / TILE * tilesZ + z / TILE]) {
                count++;
            }
        }
        return count;
    }

    /** Roughly how many of the pocket's openings are under water, whichever way the ship is lying. */
    double countWetOpenings(ServerLevel level, Pose3dc pose) {
        if (submerged <= 0) {
            return 0;
        }
        // Most are usually along the rim, high and dry. One hole in the keel mustn't get lost among them.
        Vector3d climb = climb(pose);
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

    /** Looks for water in the chunks that are loaded, remembering the last one as the next look is mostly in it too. */
    private static final class Sea {
        private final ServerLevel level;
        private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        @Nullable
        private LevelChunk chunk;
        private int chunkX = Integer.MIN_VALUE;
        private int chunkZ;

        Sea(ServerLevel level) {
            this.level = level;
        }

        @Nullable
        private LevelChunk chunkAt(int x, int z) {
            int sectionX = SectionPos.blockToSectionCoord(x);
            int sectionZ = SectionPos.blockToSectionCoord(z);
            if (sectionX != chunkX || sectionZ != chunkZ) {
                chunkX = sectionX;
                chunkZ = sectionZ;
                chunk = level.getChunkSource().getChunkNow(sectionX, sectionZ);
            }
            return chunk;
        }

        /** The surface of the highest water between two heights. */
        double height(int x, int z, double from, double to) {
            LevelChunk chunk = chunkAt(x, z);
            if (chunk != null) {
                int bottom = Math.max(Mth.floor(from), level.getMinBuildHeight());
                for (int y = Math.min(Mth.floor(to), level.getMaxBuildHeight() - 1); y >= bottom; y--) {
                    FluidState fluid = chunk.getFluidState(x, y, z);
                    if (fluid.is(FluidTags.WATER)) {
                        return y + fluid.getHeight(chunk, pos.set(x, y, z));
                    }
                }
            }
            return Double.NEGATIVE_INFINITY;
        }

        boolean covers(Vector3d point) {
            int y = Mth.floor(point.y);
            return height(Mth.floor(point.x), Mth.floor(point.z), y, y) > point.y;
        }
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
        boolean any = false;
        for (BitSet part : new BitSet[]{air.cells, shell}) {
            for (int cell = part.nextSetBit(0); cell >= 0; cell = part.nextSetBit(cell + 1)) {
                if (floodedLayers == 0 || layerOf(cell) >= floodedLayers) {
                    volume.setOccupied(space.x(cell), space.y(cell), space.z(cell), true);
                    any = true;
                }
            }
        }
        return any ? volume : null;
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
        tag.putDouble("Water", water);
        tag.putByte("Up", (byte) up.get3DDataValue());
        tag.putBoolean("Open", open);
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
        // The openings are found again by the first survey.
        AirPocket pocket = new AirPocket(new CellBox(box[0] + origin.getX(), box[1] + origin.getY(),
                box[2] + origin.getZ(), box[3], box[4], box[5], space), fluid, shell, new int[0], false);
        pocket.up = Direction.from3DDataValue(tag.getByte("Up"));
        pocket.countLayers();
        pocket.open = tag.getBoolean("Open");
        pocket.setWater(tag.getDouble("Water"));
        return pocket;
    }
}
