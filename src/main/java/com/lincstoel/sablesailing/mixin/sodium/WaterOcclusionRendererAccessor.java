package com.lincstoel.sablesailing.mixin.sodium;

import dev.ryanhcode.sable.render.region.SimpleCulledRenderRegion;
import dev.ryanhcode.sable.render.water_occlusion.WaterOcclusionRenderer;
import java.util.Set;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(WaterOcclusionRenderer.class)
public interface WaterOcclusionRendererAccessor {
    @Accessor("regions")
    Set<SimpleCulledRenderRegion> sableSailing$regions();
}
