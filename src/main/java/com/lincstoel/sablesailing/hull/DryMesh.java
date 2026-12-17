package com.lincstoel.sablesailing.hull;

import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import dev.ryanhcode.sable.render.region.SimpleCulledRenderRegion;
import dev.ryanhcode.sable.render.region.SimpleCulledRenderRegionBuilder;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import org.joml.Matrix4f;

/**
 * The sides of the dry parts of a ship, drawn like any other place that Sable hides the sea from.
 *
 * <p>Sable's own way of finding them goes through a cube as wide as the ship is long, which takes a while for a long ship
 * and has too many blocks to count for a very long one. This only looks at the dry blocks.
 */
final class DryMesh extends SimpleCulledRenderRegion {
    /** The corners of each side of a block, by the number of its direction, in the order that has it face outwards. */
    private static final int[][][] CORNERS = {
            {{0, 0, 0}, {1, 0, 0}, {1, 0, 1}, {0, 0, 1}},
            {{0, 1, 1}, {1, 1, 1}, {1, 1, 0}, {0, 1, 0}},
            {{0, 0, 0}, {0, 1, 0}, {1, 1, 0}, {1, 0, 0}},
            {{1, 0, 1}, {1, 1, 1}, {0, 1, 1}, {0, 0, 1}},
            {{0, 0, 1}, {0, 1, 1}, {0, 1, 0}, {0, 0, 0}},
            {{1, 0, 0}, {1, 1, 0}, {1, 1, 1}, {1, 0, 1}}};

    private final CellBox dry;

    /** @param dry at least one block */
    DryMesh(CellBox dry) {
        // Just the corner, as that is where Sable measures the mesh from.
        super(List.of(new BlockPos(dry.minX, dry.minY, dry.minZ)));
        this.dry = dry;
    }

    @Override
    public SimpleCulledRenderRegionBuilder createMeshBuilder(int gridSize) {
        return new Builder(dry);
    }

    @Override
    public VertexFormat getVertexFormat() {
        return DefaultVertexFormat.POSITION;
    }

    static final class Builder extends SimpleCulledRenderRegionBuilder {
        private final CellBox dry;

        Builder(CellBox dry) {
            super(0);
            this.dry = dry;
        }

        @Override
        public void add(int x, int y, int z) {
        }

        @Override
        public void render(Matrix4f matrix, VertexConsumer vertices) {
            for (int cell = dry.cells.nextSetBit(0); cell >= 0; cell = dry.cells.nextSetBit(cell + 1)) {
                int x = dry.x(cell);
                int y = dry.y(cell);
                int z = dry.z(cell);
                for (Direction side : Direction.values()) {
                    if (!dry.get(x + side.getStepX(), y + side.getStepY(), z + side.getStepZ())) {
                        for (int[] corner : CORNERS[side.get3DDataValue()]) {
                            vertices.addVertex(matrix, x - dry.minX + corner[0], y - dry.minY + corner[1],
                                    z - dry.minZ + corner[2]);
                        }
                    }
                }
            }
        }
    }
}
