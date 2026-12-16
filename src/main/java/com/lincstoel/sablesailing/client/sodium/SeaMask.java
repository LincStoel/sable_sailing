package com.lincstoel.sablesailing.client.sodium;

import com.lincstoel.sablesailing.mixin.sodium.WaterOcclusionRendererAccessor;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.ryanhcode.sable.SableClient;
import dev.ryanhcode.sable.render.region.SimpleCulledRenderRegion;
import dev.ryanhcode.sable.render.water_occlusion.WaterOcclusionRenderer;
import dev.ryanhcode.sable.sublevel.water_occlusion.WaterOcclusionContainer;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.irisshaders.iris.api.v0.IrisApi;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.neoforged.fml.ModList;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import org.lwjgl.opengl.GL11C;
import org.lwjgl.opengl.GL13C;
import org.lwjgl.opengl.GL20C;
import org.lwjgl.opengl.GL32C;

/**
 * Hides the sea from dry places when Sodium draws it. Sable only does so in the game's own renderer.
 *
 * <p>It works in the same way: just before the sea is drawn, the near and the far sides of the dry places are drawn into
 * two depth buffers, and the sea's shader then leaves out whatever lies between them. Shader packs' water goes through
 * Sodium too, so it has the same lines added to it.
 */
public final class SeaMask {
    private static final Pattern MAIN = Pattern.compile("\\bvoid\\s+main\\s*\\(\\s*(?:void)?\\s*\\)\\s*\\{");
    private static final String UNIFORMS = """
            uniform int SableSailingHideSea;
            uniform sampler2D SableSailingNear;
            uniform sampler2D SableSailingFar;
            """;
    private static final String HIDE = """

            if (SableSailingHideSea != 0) {
                ivec2 sableSailingPixel = ivec2(gl_FragCoord.xy);
                if (gl_FragCoord.z > texelFetch(SableSailingNear, sableSailingPixel, 0).r
                        && gl_FragCoord.z < texelFetch(SableSailingFar, sableSailingPixel, 0).r) {
                    discard;
                }
            }
            """;

    private static RenderTarget near;
    private static RenderTarget far;
    /** Whether there is anywhere to hide the sea from in this frame. */
    private static boolean active;

    /** Adds to the source of a fragment shader for water. */
    public static String addTo(String source) {
        Matcher main = MAIN.matcher(source);
        return main.find() ? source.substring(0, main.start()) + UNIFORMS + main.group() + HIDE + source.substring(main.end())
                : source;
    }

    /** Draws the dry places as they are seen in this frame. */
    public static void draw(Matrix4fc view, Matrix4fc projection) {
        if (isDrawingShadows()) {
            return;
        }
        Set<SimpleCulledRenderRegion> regions =
                ((WaterOcclusionRendererAccessor) SableClient.WATER_OCCLUSION_RENDERER).sableSailing$regions();
        Minecraft game = Minecraft.getInstance();
        WaterOcclusionContainer<?> container = WaterOcclusionContainer.getContainer(game.level);
        active = WaterOcclusionRenderer.isEnabled() && container != null && !regions.isEmpty();
        if (!active) {
            return;
        }
        RenderTarget screen = game.getMainRenderTarget();
        near = fit(near, screen);
        far = fit(far, screen);
        RenderSystem.enableDepthTest();
        RenderSystem.depthFunc(GL11C.GL_LEQUAL);
        RenderSystem.depthMask(true);
        RenderSystem.enableCull();
        // So that a side right in front of the eyes isn't cut off.
        GL11C.glEnable(GL32C.GL_DEPTH_CLAMP);
        Matrix4f viewCopy = new Matrix4f(view);
        Matrix4f projectionCopy = new Matrix4f(projection);
        // From inside, everything from the eyes on is dry.
        boolean inside = container.isOccluded(game.gameRenderer.getMainCamera().getPosition());
        drawSides(near, inside ? 0 : 1, GL11C.GL_BACK, regions, viewCopy, projectionCopy);
        drawSides(far, 1, GL11C.GL_FRONT, regions, viewCopy, projectionCopy);
        GL11C.glCullFace(GL11C.GL_BACK);
        GL11C.glDisable(GL32C.GL_DEPTH_CLAMP);
        screen.bindWrite(true);
    }

    private static RenderTarget fit(RenderTarget target, RenderTarget screen) {
        if (target == null) {
            return new TextureTarget(screen.width, screen.height, true, Minecraft.ON_OSX);
        }
        if (target.width != screen.width || target.height != screen.height) {
            target.resize(screen.width, screen.height, Minecraft.ON_OSX);
        }
        return target;
    }

    private static void drawSides(RenderTarget target, double background, int hiddenFaces,
            Set<SimpleCulledRenderRegion> regions, Matrix4f view, Matrix4f projection) {
        target.bindWrite(true);
        GlStateManager._clearDepth(background);
        GlStateManager._clear(GL11C.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
        GlStateManager._clearDepth(1);
        GL11C.glCullFace(hiddenFaces);
        // Only once the target is bound, as Iris swaps in the shader pack's own for anything drawn to the screen.
        RenderSystem.setShader(GameRenderer::getPositionShader);
        regions.forEach(region -> region.render(view, projection));
        RenderSystem.getShader().clear();
    }

    /** Hands what was drawn to the shader that is about to draw the sea. */
    public static void bind(int program) {
        int hide = GL20C.glGetUniformLocation(program, "SableSailingHideSea");
        if (hide < 0) {
            return;
        }
        GL20C.glUniform1i(hide, active ? 1 : 0);
        if (active) {
            // The last ones there are, which nothing else gets to.
            int unit = GL11C.glGetInteger(GL20C.GL_MAX_COMBINED_TEXTURE_IMAGE_UNITS) - 2;
            GL20C.glUniform1i(GL20C.glGetUniformLocation(program, "SableSailingNear"), unit);
            GL20C.glUniform1i(GL20C.glGetUniformLocation(program, "SableSailingFar"), unit + 1);
            // Not through GlStateManager, which only knows about the first few.
            int before = GL11C.glGetInteger(GL13C.GL_ACTIVE_TEXTURE);
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, near.getDepthTextureId());
            GL13C.glActiveTexture(GL13C.GL_TEXTURE0 + unit + 1);
            GL11C.glBindTexture(GL11C.GL_TEXTURE_2D, far.getDepthTextureId());
            GL13C.glActiveTexture(before);
        }
    }

    private static boolean isDrawingShadows() {
        return ModList.get().isLoaded("iris") && Iris.isDrawingShadows();
    }

    /** Apart, so that it is only loaded if Iris is there. */
    private static final class Iris {
        static boolean isDrawingShadows() {
            return IrisApi.getInstance().isRenderingShadowPass();
        }
    }

    private SeaMask() {
    }
}
