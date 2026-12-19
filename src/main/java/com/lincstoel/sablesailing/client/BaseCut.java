package com.lincstoel.sablesailing.client;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;

/**
 * Buffers that leave out whatever is drawn below a statue's platform, so that a figure sunk into it, as a bust is, shows
 * only what stands above. Each quad is cut where it crosses the platform's top, as it arrives, whoever draws it: the
 * figure's own boxes, vanilla's armor and held items, or another mod's.
 *
 * <p>Call {@link #finish} once drawing is done: a quad given a vertex at a time is only sure to be whole once the next
 * one starts.
 */
final class BaseCut implements MultiBufferSource {
    /** How far below the top a point may be and still count as on it, in blocks. */
    private static final float ON_TOP = 1e-4f;

    private final MultiBufferSource buffers;
    /** Takes a vertex, as given to the buffers, to its height above the platform's top in blocks. */
    private final float hx;
    private final float hy;
    private final float hz;
    private final float hw;
    private final List<Cutter> cutters = new ArrayList<>();

    /** Buffers that cut at the platform's top, for a pose stack whose matrix {@code platform} is the platform's space. */
    BaseCut(MultiBufferSource buffers, Matrix4fc platform) {
        this.buffers = buffers;
        Matrix4f toPlatform = new Matrix4f(platform).invert();
        hx = toPlatform.m01();
        hy = toPlatform.m11();
        hz = toPlatform.m21();
        hw = toPlatform.m31();
    }

    @Override
    public VertexConsumer getBuffer(RenderType type) {
        // A buffer source may end the last batch on asking for another, so nothing is left waiting in it.
        finish();
        VertexConsumer buffer = buffers.getBuffer(type);
        if (type.mode() != VertexFormat.Mode.QUADS) {
            return buffer;
        }
        Cutter cutter = new Cutter(buffer);
        cutters.add(cutter);
        return cutter;
    }

    /** Passes on the last quad of each buffer. */
    void finish() {
        for (Cutter cutter : cutters) {
            cutter.flush();
        }
        cutters.clear();
    }

    private float height(Vertex v) {
        return hx * v.x + hy * v.y + hz * v.z + hw;
    }

    private static final class Vertex {
        float x;
        float y;
        float z;
        int color = -1;
        float u;
        float v;
        int overlay = OverlayTexture.NO_OVERLAY;
        int light = 0xF000F0;
        float nx;
        float ny = 1;
        float nz;

        Vertex copy() {
            Vertex copy = new Vertex();
            copy.x = x;
            copy.y = y;
            copy.z = z;
            copy.color = color;
            copy.u = u;
            copy.v = v;
            copy.overlay = overlay;
            copy.light = light;
            copy.nx = nx;
            copy.ny = ny;
            copy.nz = nz;
            return copy;
        }

        /** The point a fraction {@code t} of the way to {@code to}. */
        Vertex toward(Vertex to, float t) {
            Vertex at = copy();
            at.x = Mth.lerp(t, x, to.x);
            at.y = Mth.lerp(t, y, to.y);
            at.z = Mth.lerp(t, z, to.z);
            at.u = Mth.lerp(t, u, to.u);
            at.v = Mth.lerp(t, v, to.v);
            at.color = FastColor.ARGB32.lerp(t, color, to.color);
            return at;
        }
    }

    /** One buffer's quads, gathered four vertices at a time and passed on cut. */
    private final class Cutter implements VertexConsumer {
        private final VertexConsumer buffer;
        private final List<Vertex> quad = new ArrayList<>(4);
        /** The vertex being given a piece at a time, which is whole once the next one starts. */
        private Vertex current;

        Cutter(VertexConsumer buffer) {
            this.buffer = buffer;
        }

        @Override
        public VertexConsumer addVertex(float x, float y, float z) {
            if (quad.size() == 4) {
                cut();
            }
            current = new Vertex();
            current.x = x;
            current.y = y;
            current.z = z;
            quad.add(current);
            return this;
        }

        @Override
        public void addVertex(float x, float y, float z, int color, float u, float v, int overlay, int light,
                float nx, float ny, float nz) {
            addVertex(x, y, z);
            current.color = color;
            current.u = u;
            current.v = v;
            current.overlay = overlay;
            current.light = light;
            current.nx = nx;
            current.ny = ny;
            current.nz = nz;
            if (quad.size() == 4) {
                cut();
            }
        }

        @Override
        public VertexConsumer setColor(int red, int green, int blue, int alpha) {
            if (current != null) {
                current.color = FastColor.ARGB32.color(alpha, red, green, blue);
            }
            return this;
        }

        @Override
        public VertexConsumer setUv(float u, float v) {
            if (current != null) {
                current.u = u;
                current.v = v;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv1(int u, int v) {
            if (current != null) {
                current.overlay = u & 0xFFFF | v << 16;
            }
            return this;
        }

        @Override
        public VertexConsumer setUv2(int u, int v) {
            if (current != null) {
                current.light = u & 0xFFFF | v << 16;
            }
            return this;
        }

        @Override
        public VertexConsumer setNormal(float x, float y, float z) {
            if (current != null) {
                current.nx = x;
                current.ny = y;
                current.nz = z;
            }
            return this;
        }

        void flush() {
            if (quad.size() == 4) {
                cut();
            }
            quad.clear();
            current = null;
        }

        /** Passes the quad on as it is, leaves it out, or passes on the part of it above the platform's top. */
        private void cut() {
            float[] heights = new float[4];
            boolean anyBelow = false;
            boolean anyAbove = false;
            for (int i = 0; i < 4; i++) {
                heights[i] = height(quad.get(i));
                anyBelow |= heights[i] < -ON_TOP;
                anyAbove |= heights[i] > ON_TOP;
            }
            if (!anyBelow) {
                for (Vertex v : quad) {
                    emit(v);
                }
            } else if (anyAbove) {
                // Round the quad, keeping the corners above and adding one wherever an edge crosses the top.
                List<Vertex> kept = new ArrayList<>(5);
                for (int i = 0; i < 4; i++) {
                    int j = (i + 1) % 4;
                    Vertex a = quad.get(i);
                    if (heights[i] >= -ON_TOP) {
                        kept.add(a);
                    }
                    if ((heights[i] < -ON_TOP) != (heights[j] < -ON_TOP)) {
                        kept.add(a.toward(quad.get(j), heights[i] / (heights[i] - heights[j])));
                    }
                }
                // Passed on as quads, each fanned from the first corner, the last of them folded in half if need be.
                for (int start = 1; start < kept.size() - 1; start += 2) {
                    emit(kept.getFirst());
                    emit(kept.get(start));
                    emit(kept.get(start + 1));
                    emit(kept.get(Math.min(start + 2, kept.size() - 1)));
                }
            }
            quad.clear();
            current = null;
        }

        private void emit(Vertex v) {
            buffer.addVertex(v.x, v.y, v.z, v.color, v.u, v.v, v.overlay, v.light, v.nx, v.ny, v.nz);
        }
    }
}
