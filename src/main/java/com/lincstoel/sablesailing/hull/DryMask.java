package com.lincstoel.sablesailing.hull;

import com.lincstoel.sablesailing.SailingConfig;
import com.lincstoel.sablesailing.mixin.WaterOcclusionRendererAccessor;
import dev.ryanhcode.sable.SableClient;
import dev.ryanhcode.sable.render.water_occlusion.WaterOcclusionRenderer;
import java.util.List;
import org.jetbrains.annotations.Nullable;

/**
 * Has Sable hide the sea from the dry parts of a ship, on the client.
 *
 * <p>They are drawn as one, as the sea is only hidden as far as the nearest side that the eye would leave a dry place by.
 * If each pocket were drawn by itself, that would be the hatch between two of them, and the sea would show beyond it from
 * when it is opened until the ship has been surveyed again.
 */
final class DryMask {
    @Nullable
    private DryMesh region;
    private boolean shown;

    /** @param changed whether other blocks are dry than the last time */
    void update(List<ShownPocket> pockets, boolean changed) {
        boolean show = SailingConfig.SHOW_HULLS.get();
        if (!changed && show == shown) {
            return;
        }
        remove();
        shown = show;
        if (show) {
            CellBox dry = CellBox.around(pockets.stream().flatMap(pocket -> pocket.parts().stream())
                    .map(part -> part.pocket().space()).toList());
            pockets.forEach(pocket -> pocket.addDryBlocks(dry));
            if (dry.cells.isEmpty()) {
                return;
            }
            WaterOcclusionRenderer renderer = SableClient.WATER_OCCLUSION_RENDERER;
            // It throws everything out when it first sees a new world, which had better not be after this is in there.
            renderer.update();
            region = new DryMesh(dry);
            ((WaterOcclusionRendererAccessor) renderer).sableSailing$regions().add(region);
        }
    }

    void remove() {
        if (region != null) {
            SableClient.WATER_OCCLUSION_RENDERER.removeRegion(region);
            region = null;
        }
    }
}
