package com.lincstoel.sablesailing.sail;

import com.lincstoel.sablesailing.SailingRegistry;
import com.simibubi.create.AllTags.AllBlockTags;
import com.simibubi.create.content.contraptions.bearing.SailBlock;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

/** What counts as a sail, and what each sail block is like. */
public final class SailBlocks {
    /** Whether the wind pushes this block. An accessory never catches it, even if it is in Create's sail tag too. */
    public static boolean catchesWind(BlockState state) {
        return AllBlockTags.WINDMILL_SAILS.matches(state) && !state.is(SailingRegistry.SAIL_ACCESSORIES);
    }

    /** Whether a winch may take this block in. */
    public static boolean isAllowed(BlockState state) {
        return AllBlockTags.WINDMILL_SAILS.matches(state) || state.is(SailingRegistry.SAIL_ACCESSORIES);
    }

    /** The axis a flat block (a sail, a carpet) faces along, or null for one that is thick all round, such as wool. */
    @Nullable
    public static Axis flatAxis(BlockState state) {
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            return null;
        }
        AABB box = shape.bounds();
        Axis thin = null;
        for (Axis axis : Axis.values()) {
            double size = box.max(axis) - box.min(axis);
            if (size <= 0.5) {
                if (thin != null) {
                    return null;
                }
                thin = axis;
            }
        }
        return thin;
    }

    /** Whether a block is about as deep as it is wide every way, as wool is, so that it would bury a roll of thin cloth. */
    static boolean isThick(BlockState state) {
        VoxelShape shape = state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
        if (shape.isEmpty()) {
            return false;
        }
        AABB box = shape.bounds();
        return Math.min(box.getXsize(), Math.min(box.getYsize(), box.getZsize())) > 0.75;
    }

    /** The dye colour in the block's name, such as that of create:light_blue_sail, or null if it has none. */
    @Nullable
    public static DyeColor color(BlockState state) {
        String path = BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath();
        for (DyeColor color : DyeColor.values()) {
            if (path.startsWith(color.getName() + "_")) {
                return color;
            }
        }
        return null;
    }

    /**
     * What to draw for a block of a set sail: cloth without its wooden frame, or the block itself if it has none.
     *
     * @param continues whether the sail goes on past a side, which then isn't stitched
     */
    public static BlockState withoutFrame(BlockState state, Predicate<Direction> continues) {
        DyeColor color = color(state);
        if (color == null || !catchesWind(state)) {
            return state;
        }
        if (state.getBlock() instanceof SailBlock) {
            return canvas(SailingRegistry.SAIL_CANVAS.get(), color, state.getValue(SailBlock.FACING), continues);
        }
        if (state.hasProperty(BlockStateProperties.AXIS) && flatAxis(state) == state.getValue(BlockStateProperties.AXIS)) {
            return canvas(SailingRegistry.CENTERED_SAIL_CANVAS.get(), color,
                    Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(BlockStateProperties.AXIS)), continues);
        }
        return state;
    }

    private static BlockState canvas(SailCanvasBlock block, DyeColor color, Direction facing, Predicate<Direction> continues) {
        BlockState canvas = block.defaultBlockState().setValue(SailCanvasBlock.COLOR, color)
                .setValue(SailCanvasBlock.FACING, facing);
        for (Map.Entry<Direction, BooleanProperty> edge : SailCanvasBlock.EDGES.entrySet()) {
            canvas = canvas.setValue(edge.getValue(), !continues.test(SailCanvasBlock.worldSide(facing, edge.getKey())));
        }
        return canvas;
    }

    private SailBlocks() {
    }
}
