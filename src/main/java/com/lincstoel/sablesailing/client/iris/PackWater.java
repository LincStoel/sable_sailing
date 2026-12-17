package com.lincstoel.sablesailing.client.iris;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import it.unimi.dsi.fastutil.objects.Object2IntMap;
import net.irisshaders.iris.api.v0.IrisApi;
import net.irisshaders.iris.shaderpack.materialmap.WorldRenderingSettings;
import net.irisshaders.iris.vertices.BlockSensitiveBufferBuilder;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.jetbrains.annotations.Nullable;

/**
 * Has shader packs draw the water in hulls as they do the sea. They tell water by which block it is, and only where the
 * world's own water is drawn, so it is kept until right after that.
 */
public final class PackWater {
    /** What Iris calls a block that is a fluid. */
    private static final byte FLUID = 1;

    @Nullable
    private static ByteBufferBuilder memory;
    /** The water in this frame so far. */
    @Nullable
    private static BufferBuilder water;

    private PackWater() {
    }

    public static boolean isPackInUse() {
        return IrisApi.getInstance().isShaderPackInUse();
    }

    /** Whether it is the sun's view that is being drawn, to see what is in the shade. */
    public static boolean isDrawingShadows() {
        return IrisApi.getInstance().isRenderingShadowPass();
    }

    /** Where to put water to have it drawn with the sea. Unlike most, it only shows from the front. */
    public static VertexConsumer buffer() {
        if (water == null) {
            if (memory == null) {
                memory = new ByteBufferBuilder(RenderType.SMALL_BUFFER_SIZE);
            }
            water = new BufferBuilder(memory, VertexFormat.Mode.QUADS, DefaultVertexFormat.BLOCK);
            Object2IntMap<BlockState> ids = WorldRenderingSettings.INSTANCE.getBlockStateIds();
            if (ids != null && water instanceof BlockSensitiveBufferBuilder builder) {
                builder.beginBlock(ids.getInt(Blocks.WATER.defaultBlockState()), FLUID, (byte) 0, 0, 0, 0);
            }
        }
        return water;
    }

    public static void onRenderStage(RenderLevelStageEvent event) {
        if (water == null || isDrawingShadows()) {
            return;
        }
        boolean draw = event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS;
        // Anything left by the time of the next frame is out of date.
        if (!draw && event.getStage() != RenderLevelStageEvent.Stage.AFTER_SKY) {
            return;
        }
        MeshData mesh = water.build();
        water = null;
        if (mesh == null) {
            return;
        }
        if (draw) {
            mesh.sortQuads(memory, RenderSystem.getVertexSorting());
            RenderType.translucent().draw(mesh);
        } else {
            mesh.close();
        }
    }
}
