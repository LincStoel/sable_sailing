package com.lincstoel.sablesailing.hull;

import net.minecraft.core.BlockPos;

/** Takes bits of water to draw that aren't just the flat top of what is in a hull. */
@FunctionalInterface
public interface WaterQuads {
    /**
     * @param block whose light it has, and which its corners are measured from
     * @param flowing whether it has the texture of flowing water, which runs the way that v goes up
     * @param corners four times x, y, z, u and v, with u and v in blocks
     */
    void add(BlockPos block, boolean flowing, double... corners);
}
