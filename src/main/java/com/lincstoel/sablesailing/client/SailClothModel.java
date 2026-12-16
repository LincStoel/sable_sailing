package com.lincstoel.sablesailing.client;

import com.google.gson.JsonDeserializationContext;
import com.google.gson.JsonObject;
import com.lincstoel.sablesailing.sail.SailCanvasBlock;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.BlockModel;
import net.minecraft.client.renderer.block.model.ItemOverrides;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ModelState;
import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.IDynamicBakedModel;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.geometry.IGeometryBakingContext;
import net.neoforged.neoforge.client.model.geometry.IGeometryLoader;
import net.neoforged.neoforge.client.model.geometry.IUnbakedGeometry;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

/**
 * A flat block of cloth, facing up, that has Create's stitching only along the sides its blockstate marks as edges of
 * the sail. Create's canvas texture has stitching on all four sides, so any other side is covered with the plain cloth
 * from the middle of it instead.
 */
record SailClothModel(float bottom, float top) implements IUnbakedGeometry<SailClothModel> {
    private static final Direction[] SIDES = {Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST};
    /** The stitching on the texture is this many pixels wide. */
    private static final float BORDER = 3;
    /** A stretch of the texture that has no stitches in any column or row. */
    private static final float PLAIN_FROM = 6;
    private static final float PLAIN_TO = 10;

    @Override
    public BakedModel bake(IGeometryBakingContext context, ModelBaker baker, Function<Material, TextureAtlasSprite> sprites,
            ModelState state, ItemOverrides overrides) {
        TextureAtlasSprite sprite = sprites.apply(context.getMaterial("cloth"));
        List<List<BakedQuad>> quads = new ArrayList<>();
        for (int edges = 0; edges < 1 << SIDES.length; edges++) {
            quads.add(cloth(edges, sprite, state));
        }
        return new Baked(quads, sprite);
    }

    private List<BakedQuad> cloth(int edges, TextureAtlasSprite sprite, ModelState state) {
        List<BakedQuad> quads = new ArrayList<>();
        float[] cuts = {0, BORDER, 16 - BORDER, 16};
        for (int column = 0; column < 3; column++) {
            for (int row = 0; row < 3; row++) {
                boolean xEdge = column == 0 && has(edges, Direction.WEST) || column == 2 && has(edges, Direction.EAST);
                boolean zEdge = row == 0 && has(edges, Direction.NORTH) || row == 2 && has(edges, Direction.SOUTH);
                float x0 = cuts[column];
                float x1 = cuts[column + 1];
                float z0 = cuts[row];
                float z1 = cuts[row + 1];
                // Stitches run the length of an edge, up to a corner that is only an edge on one side.
                boolean plainX = !xEdge && (column != 1 || !zEdge);
                boolean plainZ = !zEdge && (row != 1 || !xEdge);
                float u0 = plainX ? PLAIN_TO : 16 - x0;
                float u1 = plainX ? PLAIN_FROM : 16 - x1;
                float v0 = plainZ ? PLAIN_TO : 16 - z0;
                float v1 = plainZ ? PLAIN_FROM : 16 - z1;
                Vector3f from = new Vector3f(x0, bottom, z0);
                Vector3f to = new Vector3f(x1, top, z1);
                quads.add(face(from, to, Direction.UP, new float[]{u0, v0, u1, v1}, sprite, state));
                quads.add(face(from, to, Direction.DOWN, new float[]{u0, v1, u1, v0}, sprite, state));
            }
        }
        for (Direction side : SIDES) {
            float[] uv = has(edges, side) ? new float[]{0, 0, 16, top - bottom}
                    : new float[]{PLAIN_FROM, PLAIN_FROM, PLAIN_TO, PLAIN_TO};
            quads.add(face(new Vector3f(0, bottom, 0), new Vector3f(16, top, 16), side, uv, sprite, state));
        }
        return List.copyOf(quads);
    }

    private static BakedQuad face(Vector3f from, Vector3f to, Direction side, float[] uv, TextureAtlasSprite sprite, ModelState state) {
        BlockElementFace face = new BlockElementFace(null, BlockElementFace.NO_TINT, "cloth", new BlockFaceUV(uv, 0));
        return BlockModel.bakeFace(new BlockElement(from, to, Map.of(side, face), null, true), face, sprite, side, state);
    }

    private static boolean has(int edges, Direction side) {
        for (int i = 0; i < SIDES.length; i++) {
            if (SIDES[i] == side) {
                return (edges & 1 << i) != 0;
            }
        }
        return false;
    }

    /** Reads {@code "bottom"} and {@code "top"}, the heights of the cloth's two faces in pixels. */
    static final class Loader implements IGeometryLoader<SailClothModel> {
        @Override
        public SailClothModel read(JsonObject json, JsonDeserializationContext context) {
            return new SailClothModel(GsonHelper.getAsFloat(json, "bottom"), GsonHelper.getAsFloat(json, "top"));
        }
    }

    /** @param quads the cloth for each combination of edges */
    private record Baked(List<List<BakedQuad>> quads, TextureAtlasSprite sprite) implements IDynamicBakedModel {
        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
                ModelData data, @Nullable RenderType renderType) {
            if (side != null) {
                return List.of();
            }
            int edges = 0;
            for (int i = 0; i < SIDES.length; i++) {
                if (state == null || !(state.getBlock() instanceof SailCanvasBlock)
                        || state.getValue(SailCanvasBlock.EDGES.get(SIDES[i]))) {
                    edges |= 1 << i;
                }
            }
            return quads.get(edges);
        }

        @Override
        public boolean useAmbientOcclusion() {
            return true;
        }

        @Override
        public boolean isGui3d() {
            return true;
        }

        @Override
        public boolean usesBlockLight() {
            return true;
        }

        @Override
        public boolean isCustomRenderer() {
            return false;
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return sprite;
        }

        @Override
        public ItemOverrides getOverrides() {
            return ItemOverrides.EMPTY;
        }
    }
}
