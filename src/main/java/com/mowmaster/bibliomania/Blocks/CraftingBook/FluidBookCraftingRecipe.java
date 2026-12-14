package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mowmaster.bibliomania.Items.RecipeRegistry;
import net.minecraft.core.NonNullList;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// Books of Fluids in any crafting grid (serializer bibliomania:fluid_book_crafting): a book holding at least a bucket
// of a fluid with a bucket item counts as that bucket, so every recipe using buckets of water, lava, milk... takes the
// book instead. The book stays in the grid with a bucket's worth (1000 mB) less; the recipe's other leftovers are the
// same as with buckets.
// It works by asking the recipes again with each book swapped for its bucket (`substitute`); that grid has no books,
// so this recipe never matches it itself.
public class FluidBookCraftingRecipe extends CustomRecipe
{
    public static final FluidBookCraftingRecipe INSTANCE = new FluidBookCraftingRecipe();

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        if (!(level instanceof ServerLevel serverLevel) || !hasFluidBook(input)) return false;
        return find(serverLevel, substitute(input)) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        // assemble isn't given the level: the server's (recipes are the same in every dimension)
        ServerLevel level = level();
        if (level == null) return ItemStack.EMPTY;
        CraftingInput swapped = substitute(input);
        CraftingRecipe recipe = find(level, swapped);
        return recipe == null ? ItemStack.EMPTY : recipe.assemble(swapped);
    }

    // What the bucket recipe leaves, except that each book stays, a bucket's worth emptier
    @Override
    public NonNullList<ItemStack> getRemainingItems(CraftingInput input)
    {
        NonNullList<ItemStack> remaining = NonNullList.withSize(input.size(), ItemStack.EMPTY);
        ServerLevel level = level();
        CraftingInput swapped = substitute(input);
        CraftingRecipe recipe = level == null ? null : find(level, swapped);
        if (recipe != null)
        {
            NonNullList<ItemStack> theirs = recipe.getRemainingItems(swapped);
            for (int slot = 0; slot < remaining.size() && slot < theirs.size(); slot++) remaining.set(slot, theirs.get(slot));
        }
        for (int slot = 0; slot < input.size(); slot++)
        {
            ItemStack stack = input.getItem(slot);
            if (!CraftingBookCrafting.fluidBucket(stack).isEmpty()) remaining.set(slot, CraftingBookCrafting.drained(stack.copyWithCount(1)));
        }
        return remaining;
    }

    @Override
    public RecipeSerializer<FluidBookCraftingRecipe> getSerializer()
    {
        return RecipeRegistry.FLUID_BOOK_CRAFTING.get();
    }

    private static boolean hasFluidBook(CraftingInput input)
    {
        for (int slot = 0; slot < input.size(); slot++)
        {
            if (!CraftingBookCrafting.fluidBucket(input.getItem(slot)).isEmpty()) return true;
        }
        return false;
    }

    // The same grid with each Book of Fluids swapped for its bucket
    private static CraftingInput substitute(CraftingInput input)
    {
        List<ItemStack> items = new ArrayList<>(input.size());
        for (int slot = 0; slot < input.size(); slot++)
        {
            ItemStack stack = input.getItem(slot);
            ItemStack bucket = CraftingBookCrafting.fluidBucket(stack);
            items.add(bucket.isEmpty() ? stack : bucket);
        }
        return CraftingInput.of(input.width(), input.height(), items);
    }

    private static @Nullable CraftingRecipe find(ServerLevel level, CraftingInput input)
    {
        Optional<RecipeHolder<CraftingRecipe>> found = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level);
        // Never this recipe itself (it can't match a grid without books, but to be sure)
        return found.map(RecipeHolder::value).filter(recipe -> !(recipe instanceof FluidBookCraftingRecipe)).orElse(null);
    }

    private static @Nullable ServerLevel level()
    {
        MinecraftServer server = ServerLifecycleHooks.getCurrentServer();
        return server == null ? null : server.overworld();
    }
}
