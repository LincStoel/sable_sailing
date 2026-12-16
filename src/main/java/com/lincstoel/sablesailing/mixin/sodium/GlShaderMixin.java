package com.lincstoel.sablesailing.mixin.sodium;

import com.lincstoel.sablesailing.client.sodium.SeaMask;
import java.util.Set;
import net.caffeinemc.mods.sodium.client.gl.shader.GlShader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderParser.ParsedShader;
import net.caffeinemc.mods.sodium.client.gl.shader.ShaderType;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Both Sodium's own shaders and those that Iris makes for it out of shader packs' come through here. */
@Mixin(GlShader.class)
abstract class GlShaderMixin {
    @Unique
    private static final Set<String> SABLE_SAILING$WATER = Set.of("sodium:blocks/block_layer_opaque.fsh",
            "iris:sodium-shader-translucent");

    @ModifyVariable(method = "<init>", at = @At("HEAD"), argsOnly = true)
    private static ParsedShader sableSailing$hideSea(ParsedShader shader, ShaderType type, ResourceLocation name) {
        return type == ShaderType.FRAGMENT && SABLE_SAILING$WATER.contains(name.toString())
                ? new ParsedShader(SeaMask.addTo(shader.src()), shader.includeIds()) : shader;
    }
}
