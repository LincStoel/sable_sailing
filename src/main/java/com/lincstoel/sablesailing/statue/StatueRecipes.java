package com.lincstoel.sablesailing.statue;

import com.lincstoel.sablesailing.SailingRegistry;
import java.util.List;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.NonNullList;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.GrindstoneEvent;
import org.jetbrains.annotations.Nullable;

/** Crafting a statue's pose onto another, and clearing one back to standing in a crafting grid or at a grindstone. */
public final class StatueRecipes {
    /**
     * A posed statue with an unposed one of the same model: the unposed one takes the pose, and the posed one stays in
     * the grid, as a written book does when copied. Two posed statues make nothing.
     */
    public static final class Copying extends CustomRecipe {
        public Copying(CraftingBookCategory category) {
            super(category);
        }

        @Override
        public boolean matches(CraftingInput input, Level level) {
            return pair(input) != null;
        }

        @Override
        public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
            int[] pair = pair(input);
            return pair == null ? ItemStack.EMPTY
                    : StatueItem.withPoseOf(input.getItem(pair[1]), input.getItem(pair[0]));
        }

        @Override
        public NonNullList<ItemStack> getRemainingItems(CraftingInput input) {
            NonNullList<ItemStack> remaining = super.getRemainingItems(input);
            int[] pair = pair(input);
            if (pair != null) {
                remaining.set(pair[0], input.getItem(pair[0]).copyWithCount(1));
            }
            return remaining;
        }

        /** Where the posed and the unposed statue are, if those two are all there is. */
        private static int @Nullable [] pair(CraftingInput input) {
            int posed = -1;
            int unposed = -1;
            for (int i = 0; i < input.size(); i++) {
                ItemStack stack = input.getItem(i);
                if (stack.isEmpty()) {
                    continue;
                }
                if (!StatueItem.isStatue(stack)) {
                    return null;
                }
                if (StatueItem.isPosed(stack)) {
                    if (posed >= 0) {
                        return null;
                    }
                    posed = i;
                } else {
                    if (unposed >= 0) {
                        return null;
                    }
                    unposed = i;
                }
            }
            if (posed < 0 || unposed < 0
                    || StatueItem.model(input.getItem(posed)) != StatueItem.model(input.getItem(unposed))) {
                return null;
            }
            return new int[] {posed, unposed};
        }

        @Override
        public boolean canCraftInDimensions(int width, int height) {
            return width * height >= 2;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return SailingRegistry.STATUE_COPYING.get();
        }
    }

    /** A posed statue alone: a blank one of the same model. */
    public static final class Clearing extends CustomRecipe {
        public Clearing(CraftingBookCategory category) {
            super(category);
        }

        @Override
        public boolean matches(CraftingInput input, Level level) {
            return alone(input) != null;
        }

        @Override
        public ItemStack assemble(CraftingInput input, HolderLookup.Provider registries) {
            ItemStack posed = alone(input);
            return posed == null ? ItemStack.EMPTY : StatueItem.blank(1, StatueItem.model(posed));
        }

        @Override
        public boolean canCraftInDimensions(int width, int height) {
            return width * height >= 1;
        }

        @Override
        public RecipeSerializer<?> getSerializer() {
            return SailingRegistry.STATUE_CLEARING.get();
        }
    }

    /** The only thing in a grid, if it is a posed statue. */
    @Nullable
    private static ItemStack alone(CraftingInput input) {
        return input.ingredientCount() == 1 ? posed(input.items()) : null;
    }

    /** The only one of some items that isn't empty, if it is a posed statue. */
    @Nullable
    private static ItemStack posed(Iterable<ItemStack> items) {
        ItemStack found = null;
        for (ItemStack stack : items) {
            if (stack.isEmpty()) {
                continue;
            }
            if (found != null) {
                return null;
            }
            found = stack;
        }
        return found != null && StatueItem.isStatue(found) && StatueItem.isPosed(found) ? found : null;
    }

    /** A posed statue alone in a grindstone comes out blank, the whole stack at once. */
    public static void onGrindstonePlace(GrindstoneEvent.OnPlaceItem event) {
        ItemStack cleared = posed(List.of(event.getTopItem(), event.getBottomItem()));
        if (cleared != null) {
            event.setOutput(StatueItem.blank(cleared.getCount(), StatueItem.model(cleared)));
            event.setXp(0);
        }
    }

    private StatueRecipes() {
    }
}
