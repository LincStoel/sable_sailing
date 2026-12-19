package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SailingRegistry;
import java.util.List;
import org.jetbrains.annotations.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.block.Block;

/**
 * A statue as an item. A broken one keeps what it is carved as and its pose, though not which way it faced, which is
 * set again from the player who places it. One standing straight is blank.
 */
public class StatueItem extends BlockItem {
    public StatueItem(Block block, Properties properties) {
        super(block, properties);
    }

    /** What a statue item is carved as, which a stonecutter changes. */
    public static StatueModel model(ItemStack stack) {
        return stack.getOrDefault(SailingRegistry.STATUE_MODEL.get(), StatueModel.PLAYER);
    }

    /**
     * The pose kept by a statue item, facing the platform's front, or null if it stands straight. One of another model
     * than the item's, as a command could give, counts for nothing.
     */
    @Nullable
    public static FigurePose pose(ItemStack stack) {
        FigurePose pose = stack.get(SailingRegistry.FIGURE_POSE.get());
        return pose == null || pose.model() != model(stack) ? null : pose.copy();
    }

    public static boolean isPosed(ItemStack stack) {
        return pose(stack) != null;
    }

    public static boolean isStatue(ItemStack stack) {
        return stack.is(SailingRegistry.STATUE.get().asItem());
    }

    /**
     * Gives an item a pose, or takes it away if the pose stands straight. Which way it faces isn't kept, so that items
     * posed alike stack.
     */
    public static void setPose(ItemStack stack, @Nullable FigurePose pose) {
        if (pose == null || pose.isStraight()) {
            stack.remove(SailingRegistry.FIGURE_POSE.get());
            return;
        }
        FigurePose kept = pose.copy();
        kept.setYaw(0);
        stack.set(SailingRegistry.FIGURE_POSE.get(), kept);
    }

    /** A blank statue, standing straight and made of its own stone. */
    public static ItemStack blank(int count, StatueModel model) {
        ItemStack stack = new ItemStack(SailingRegistry.STATUE.get(), count);
        if (model != StatueModel.PLAYER) {
            stack.set(SailingRegistry.STATUE_MODEL.get(), model);
        }
        return stack;
    }

    /** "Creeper Statue" and so on, for any but a player's, which is just a statue. */
    @Override
    public String getDescriptionId(ItemStack stack) {
        return model(stack).descriptionId();
    }

    /** Copies one statue's pose onto another. */
    public static ItemStack withPoseOf(ItemStack target, ItemStack source) {
        ItemStack copy = target.copyWithCount(1);
        setPose(copy, pose(source));
        return copy;
    }

    @Override
    public boolean canGrindstoneRepair(ItemStack stack) {
        return isStatue(stack) && isPosed(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
        if (isPosed(stack)) {
            tooltip.add(Component.translatable("item.sable_sailing.statue.posed").withStyle(ChatFormatting.GRAY));
        }
    }
}
