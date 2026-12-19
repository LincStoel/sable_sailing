package com.lincstoel.sablesailing.hull;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.physics.chunk.VoxelNeighborhoodState;
import it.unimi.dsi.fastutil.ints.IntList;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FlowingFluid;
import net.minecraft.world.level.material.FluidState;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/** Looks for water in the chunks that are loaded, remembering the last one as the next look is mostly in it too. */
final class Sea {
    /** The height of the sea around a ship is usually looked up once for every square of this many columns. */
    static final int TILE = 4;

    private final Level level;
    private final BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
    @Nullable
    private LevelChunk chunk;
    private int chunkX = Integer.MIN_VALUE;
    private int chunkZ;

    Sea(Level level) {
        this.level = level;
    }

    /** How high the ship's own axes climb in the world, each over one block. */
    static Vector3d climb(Pose3dc pose) {
        return new Vector3d(pose.transformNormal(new Vector3d(1, 0, 0)).y, pose.transformNormal(new Vector3d(0, 1, 0)).y,
                pose.transformNormal(new Vector3d(0, 0, 1)).y);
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

    /**
     * Whether the water here is falling through the air, or is about to, rather than part of a sea. In the middle of a
     * waterfall there is no air beside it, but no still water either.
     */
    private boolean isStream(LevelChunk chunk, int x, int y, int z) {
        if (!isFallingAt(chunk, x, y, z)) {
            return false;
        }
        boolean besideStillWater = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int nextX = x + side.getStepX();
            int nextZ = z + side.getStepZ();
            LevelChunk beside = chunkAt(nextX, nextZ);
            if (beside == null) {
                continue;
            }
            if (beside.getBlockState(pos.set(nextX, y, nextZ)).isAir()) {
                return true;
            }
            besideStillWater |= beside.getFluidState(nextX, y, nextZ).is(FluidTags.WATER)
                    && !isFallingAt(beside, nextX, y, nextZ);
        }
        return !besideStillWater;
    }

    /** Whether the water here is falling, or is about to. */
    private static boolean isFallingAt(LevelChunk chunk, int x, int y, int z) {
        return isFalling(chunk.getFluidState(x, y, z)) || isFalling(chunk.getFluidState(x, y - 1, z));
    }

    private static boolean isFalling(FluidState fluid) {
        return fluid.hasProperty(FlowingFluid.FALLING) && fluid.getValue(FlowingFluid.FALLING);
    }

    /** The surface of the highest water between two heights, or negative infinity if there is none. Streams don't count. */
    private double height(int x, int z, double from, double to) {
        LevelChunk chunk = chunkAt(x, z);
        if (chunk != null) {
            int bottom = Math.max(Mth.floor(from), level.getMinBuildHeight());
            for (int y = Math.min(Mth.floor(to), level.getMaxBuildHeight() - 1); y >= bottom; y--) {
                FluidState fluid = chunk.getFluidState(x, y, z);
                if (fluid.is(FluidTags.WATER) && !isStream(chunk, x, y, z)) {
                    return y + fluid.getHeight(chunk, pos.set(x, y, z));
                }
            }
        }
        return Double.NEGATIVE_INFINITY;
    }

    /** The surface of the sea in the middle of a square of columns of a box on a ship, as far up and down as the box goes. */
    double heightAt(Pose3dc pose, Vector3d climb, CellBox box, int x, int z, int size) {
        double reach = (Math.abs(climb.x) * size + Math.abs(climb.y) * box.sizeY + Math.abs(climb.z) * size) / 2;
        Vector3d middle = pose.transformPosition(new Vector3d(box.minX + x + Math.min(size, box.sizeX - x) / 2.0,
                box.minY + box.sizeY / 2.0, box.minZ + z + Math.min(size, box.sizeZ - z) / 2.0));
        return height(Mth.floor(middle.x), Mth.floor(middle.z), middle.y - reach, middle.y + reach);
    }

    /** The surface of the sea within a block of a point, or higher up if it is well under. Negative infinity if there is none. */
    double heightNear(Vector3d point) {
        return heightNear(point, 1);
    }

    /** The same within some other distance of the point. */
    double heightNear(Vector3d point, double reach) {
        return height(Mth.floor(point.x), Mth.floor(point.z), point.y - reach, point.y + reach);
    }

    /** Whether a point is under water of any kind, streams included. */
    boolean covers(Vector3d point) {
        int y = Mth.floor(point.y);
        int x = Mth.floor(point.x);
        int z = Mth.floor(point.z);
        LevelChunk chunk = chunkAt(x, z);
        if (chunk == null) {
            return false;
        }
        FluidState fluid = chunk.getFluidState(x, y, z);
        return fluid.is(FluidTags.WATER) && y + fluid.getHeight(chunk, pos.set(x, y, z)) > point.y;
    }

    /**
     * Whether Sable leaves a ship's block alone here, though the sea may seem to cover it: in seagrass, coral, a waterlogged
     * block or anything else that isn't water itself or kelp. Not in the air, as how deep a block is tells about that.
     */
    boolean isDragless(double x, double y, double z) {
        int blockX = Mth.floor(x);
        int blockZ = Mth.floor(z);
        LevelChunk chunk = chunkAt(blockX, blockZ);
        if (chunk == null) {
            return false;
        }
        BlockState state = chunk.getBlockState(pos.set(blockX, Mth.floor(y), blockZ));
        return !state.isAir() && !VoxelNeighborhoodState.isLiquid(state);
    }

    /** The sea around a whole ship at some moment, and how the ship lay in it. */
    static final class Around {
        private final Pose3d pose;
        private final CellBox box;
        private final int tile;
        private final int tilesZ;
        private final double[] levels;

        /** @param tile how many columns each way to look up the height of the sea for at once */
        Around(Level level, Pose3dc pose, CellBox box, int tile) {
            this.pose = new Pose3d(pose);
            this.box = box;
            this.tile = tile;
            tilesZ = Mth.positiveCeilDiv(box.sizeZ, tile);
            levels = new double[Mth.positiveCeilDiv(box.sizeX, tile) * tilesZ];
            Vector3d climb = climb(pose);
            Sea sea = new Sea(level);
            for (int i = 0; i < levels.length; i++) {
                levels[i] = sea.heightAt(pose, climb, box, i / tilesZ * tile, i % tilesZ * tile, tile);
            }
        }

        /** How many of these blocks of a space on the ship were below the sea. */
        int countSubmerged(CellBox space, IntList cells) {
            Vector3d climb = climb(pose);
            double cornerHeight = pose.transformPosition(new Vector3d(box.minX, box.minY, box.minZ)).y;
            int count = 0;
            for (int cell : cells) {
                int x = space.x(cell) - box.minX;
                int y = space.y(cell) - box.minY;
                int z = space.z(cell) - box.minZ;
                double height = cornerHeight + climb.x * (x + 0.5) + climb.y * (y + 0.5) + climb.z * (z + 0.5);
                if (height < levels[x / tile * tilesZ + z / tile]) {
                    count++;
                }
            }
            return count;
        }
    }
}
