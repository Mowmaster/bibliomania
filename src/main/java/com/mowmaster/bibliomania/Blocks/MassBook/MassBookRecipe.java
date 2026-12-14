package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mowmaster.bibliomania.Blocks.Book.BookItem;
import com.mowmaster.bibliomania.Blocks.BlockRegistry;
import com.mowmaster.bibliomania.Items.RecipeRegistry;
import com.mowmaster.mowlib.paging.PagedContents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CustomRecipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

// A storage book (grass, wool, leather, phantom, shulker or boss) and a barrel, anywhere in the grid, make that cover's
// Mass Book (serializer bibliomania:mass_book). The storage book's page count gives the tier (8 pages: none, 12 copper,
// 16 iron, 24 gold, 32 diamond, 48 netherite, 64 nether star), which multiplies the Mass Book's capacity (x1 to x4).
// Whatever the storage book held is lost: the Mass Book starts empty.
public class MassBookRecipe extends CustomRecipe
{
    public static final MassBookRecipe INSTANCE = new MassBookRecipe();

    @Override
    public boolean matches(CraftingInput input, Level level)
    {
        return book(input) != null;
    }

    @Override
    public ItemStack assemble(CraftingInput input)
    {
        ItemStack book = book(input);
        if (book == null) return ItemStack.EMPTY;
        Item mass = BlockRegistry.massBookFor(((BookItem) book.getItem()).getBlock());
        if (mass == null) return ItemStack.EMPTY;
        ItemStack result = new ItemStack(mass);
        PagedContents pages = ((BookItem) book.getItem()).contents(book);
        MassBookItem.setContents(result, MassContents.EMPTY.withTier(MassContents.tierForPages(pages.pages())));
        return result;
    }

    @Override
    public RecipeSerializer<MassBookRecipe> getSerializer()
    {
        return RecipeRegistry.MASS_BOOK.get();
    }

    // The storage book, when the grid is exactly one storage book with a Mass Book version and one barrel
    private static @Nullable ItemStack book(CraftingInput input)
    {
        ItemStack book = null;
        boolean barrel = false;
        for (int slot = 0; slot < input.size(); slot++)
        {
            ItemStack stack = input.getItem(slot);
            if (stack.isEmpty()) continue;
            if (stack.is(Items.BARREL))
            {
                if (barrel) return null;
                barrel = true;
            }
            else if (stack.getItem() instanceof BookItem item && BlockRegistry.massBookFor(item.getBlock()) != null)
            {
                if (book != null) return null;
                book = stack;
            }
            else return null;
        }
        return barrel ? book : null;
    }
}
