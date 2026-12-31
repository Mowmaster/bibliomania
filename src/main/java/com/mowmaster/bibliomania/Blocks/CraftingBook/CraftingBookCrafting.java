package com.mowmaster.bibliomania.Blocks.CraftingBook;

import net.minecraft.resources.Identifier;
import java.util.Map;
import java.util.HashMap;
import java.util.Comparator;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import com.mowmaster.mowlib.transport.ItemTransportStorage;
import com.mowmaster.mowlib.transport.TransportStorage;
import com.mowmaster.mowlib.transport.TransportTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.NonNullList;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

// The Crafting Book's crafting (server only: recipes live on the server).
// - The 3x3 grid is looked up like a crafting table's (vanilla's CraftingInput: trimmed to the used rows and columns;
//   ofPositioned also says where the trimmed grid starts, so the recipe's leftovers find their slots again).
// - A Book of Fluids holding at least a bucket of a fluid that has a bucket item counts as that bucket; crafting
//   takes a bucket's worth out of the book, which stays in its slot (fluidBucket / drained). The same goes for
//   crafting tables (FluidBookCraftingRecipe).
// - Each craft uses one of every used slot, but never the last of a stackable item: on the ground the book stops
//   there; on a Reading Lectern that last one comes from the library instead.
// - What a recipe leaves behind: the same item (a tool that took damage, something unchanged) stays in its slot;
//   anything else (an empty bucket or bottle) comes out with the result.
// - On a lectern, an unstackable item used up (a bucket of water, a potion) is refilled from the library, exactly
//   the same (a bucket is filled from the library's fluid books and an empty bucket): if the library hasn't got it,
//   nothing is crafted. A tool or weapon used up is replaced by one like it from the library, worn or not, if there is one.
public final class CraftingBookCrafting
{
    private CraftingBookCrafting() {}

    public static final int BUCKET = 1000;
    // The most a grid can be crafted, for "how many can be made" when nothing in it runs out
    private static final int MAX_COUNT = 9999;

    // ---- Books of Fluids as buckets ----

    // The bucket a Book of Fluids stands in for (one bucket of its fluid, if it holds a bucket's worth and the fluid
    // has a bucket item), or EMPTY for anything else
    public static ItemStack fluidBucket(ItemStack book)
    {
        TransportStorage<FluidResource> fluids = fluids(book);
        if (fluids == null || fluids.getAmountAsLong(0) < BUCKET) return ItemStack.EMPTY;
        FluidResource fluid = fluids.getResource(0);
        if (fluid.isEmpty()) return ItemStack.EMPTY;
        Item bucket = fluid.getFluid().getBucket();
        return bucket == Items.AIR ? ItemStack.EMPTY : new ItemStack(bucket);
    }

    // How many buckets the book can still give (0 for anything that isn't a Book of Fluids)
    public static long fluidBuckets(ItemStack book)
    {
        TransportStorage<FluidResource> fluids = fluids(book);
        return fluids == null ? 0 : fluids.getAmountAsLong(0) / BUCKET;
    }

    // A copy of the book with a bucket's worth taken out. Opens a root transaction of its own: never call it while
    // another one is open.
    public static ItemStack drained(ItemStack book)
    {
        ItemStack copy = book.copy();
        TransportStorage<FluidResource> fluids = fluids(copy);
        if (fluids == null) return copy;
        FluidResource fluid = fluids.getResource(0);
        // ItemTransportStorage writes the book's contents component back when the transaction commits
        try (Transaction transaction = Transaction.openRoot())
        {
            fluids.extract(fluid, BUCKET, transaction);
            transaction.commit();
        }
        return copy;
    }

    private static @Nullable TransportStorage<FluidResource> fluids(ItemStack stack)
    {
        if (stack.isEmpty()) return null;
        ItemTransportStorage storage = ItemTransportStorage.open(stack);
        if (storage == null || storage.type() != TransportTypes.FLUIDS.get()) return null;
        return storage.handler(TransportTypes.FLUIDS.get());
    }

    // The 3x3 grid as a recipe sees it: one of each slot's item, Books of Fluids as their buckets
    public static List<ItemStack> recipeGrid(CraftingContents contents)
    {
        List<ItemStack> grid = new ArrayList<>(CraftingContents.SIZE);
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            ItemStack one = contents.one(slot);
            ItemStack bucket = fluidBucket(one);
            grid.add(bucket.isEmpty() ? one : bucket);
        }
        return grid;
    }

    // The same in a library: a tag slot stands for the item of its tag that the library has most of (the tag's first
    // item, as above, while it has none: the recipe still shows). One look per tag, so slots sharing a tag agree.
    public static List<ItemStack> recipeGrid(CraftingContents contents, @Nullable LibraryControllerBlockEntity library)
    {
        List<ItemStack> grid = recipeGrid(contents);
        if (library == null) return grid;
        Map<Identifier, ItemStack> chosen = new HashMap<>();
        for (CraftingContents.TagSlot tag : contents.tags())
        {
            ItemStack most = chosen.computeIfAbsent(tag.tag(), id -> library.mostOf(CraftingContents.tagKey(id)));
            if (!most.isEmpty()) grid.set(tag.slot(), most);
        }
        return grid;
    }

    // ---- The recipe ----

    // A matched recipe: what it makes, what it leaves in each of the 9 slots (EMPTY: nothing), which recipe it is and
    // how many recipes match the grid
    public record Match(ItemStack result, List<ItemStack> leftovers, Identifier recipe, int recipes) {}

    // The grid's recipe: the picked one (`chosen`) if it still matches, else vanilla's own pick
    public static @Nullable Match match(ServerLevel level, List<ItemStack> grid, Optional<Identifier> chosen)
    {
        // ofPositioned: the trimmed input plus where it starts (left, top) in the full grid
        CraftingInput.Positioned positioned = CraftingInput.ofPositioned(3, 3, grid);
        CraftingInput input = positioned.input();
        if (input.isEmpty()) return null;
        List<RecipeHolder<CraftingRecipe>> found = recipesFor(level, input);
        if (found.isEmpty()) return null;
        RecipeHolder<CraftingRecipe> holder = found.getFirst();
        for (RecipeHolder<CraftingRecipe> each : found)
        {
            if (chosen.isPresent() && each.id().identifier().equals(chosen.get())) holder = each;
        }
        CraftingRecipe recipe = holder.value();
        ItemStack result = recipe.assemble(input);
        if (result.isEmpty()) return null;
        NonNullList<ItemStack> remaining = recipe.getRemainingItems(input);
        List<ItemStack> leftovers = new ArrayList<>(CraftingContents.SIZE);
        for (int slot = 0; slot < CraftingContents.SIZE; slot++) leftovers.add(ItemStack.EMPTY);
        for (int index = 0; index < remaining.size() && index < input.size(); index++)
        {
            int x = index % input.width() + positioned.left();
            int y = index / input.width() + positioned.top();
            leftovers.set(y * 3 + x, remaining.get(index));
        }
        return new Match(result, leftovers, holder.id().identifier(), found.size());
    }

    // Every crafting recipe the grid matches that makes something: vanilla's own pick first (what a crafting table
    // makes), then the others by id, so the order is the same every time. recipeMap().getRecipesFor: every match, where
    // getRecipeFor stops at the first.
    public static List<RecipeHolder<CraftingRecipe>> recipesFor(ServerLevel level, CraftingInput input)
    {
        Optional<RecipeHolder<CraftingRecipe>> first = level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level);
        if (first.isEmpty()) return List.of();
        List<RecipeHolder<CraftingRecipe>> found = new ArrayList<>();
        found.add(first.get());
        level.recipeAccess().recipeMap().getRecipesFor(RecipeType.CRAFTING, input, level)
                .filter(holder -> !holder.id().equals(first.get().id()) && !holder.value().assemble(input).isEmpty())
                .sorted(Comparator.comparing((RecipeHolder<CraftingRecipe> holder) -> holder.id().identifier().toString()))
                .forEach(found::add);
        return found;
    }

    // The contents set to the next (step 1) or previous (-1) recipe the grid matches; unchanged with fewer than two.
    // The first (vanilla's pick) is kept as no pick, so the book follows vanilla if the recipes change.
    public static CraftingContents cycleRecipe(ServerLevel level, CraftingContents contents, int step)
    {
        CraftingInput input = CraftingInput.ofPositioned(3, 3, recipeGrid(contents)).input();
        if (input.isEmpty()) return contents;
        List<RecipeHolder<CraftingRecipe>> found = recipesFor(level, input);
        if (found.size() < 2) return contents;
        int current = 0;
        for (int index = 0; index < found.size(); index++)
        {
            if (contents.recipe().isPresent() && found.get(index).id().identifier().equals(contents.recipe().get())) current = index;
        }
        int next = Math.floorMod(current + step, found.size());
        return contents.withRecipe(next == 0 ? Optional.empty() : Optional.of(found.get(next).id().identifier()));
    }

    // The contents with their result and craftable count worked out again (call after every change, on the server)
    public static CraftingContents refresh(ServerLevel level, CraftingContents contents)
    {
        Match match = match(level, recipeGrid(contents), contents.recipe());
        if (match == null) return contents.withResult(ItemStack.EMPTY, 0, 0);
        return contents.withResult(match.result(), craftable(contents, match), match.recipes());
    }

    // How many times the grid can be crafted on its own (no library): the smallest of each used slot's supply
    private static int craftable(CraftingContents contents, Match match)
    {
        return craftable(contents, match, null);
    }

    // The same, counting what the library can top up with (a Crafting Book open on a Reading Lectern)
    public static int craftableWith(ServerLevel level, CraftingContents contents, @Nullable LibraryControllerBlockEntity library)
    {
        Match match = match(level, recipeGrid(contents, library), contents.recipe());
        return match == null ? 0 : craftable(contents, match, library);
    }

    private static int craftable(CraftingContents contents, Match match, @Nullable LibraryControllerBlockEntity library)
    {
        long count = MAX_COUNT;
        List<Shared> shared = new ArrayList<>();
        Map<Identifier, ItemStack> chosen = new HashMap<>();
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            Optional<Identifier> tag = contents.tag(slot);
            if (tag.isPresent())
            {
                // A tag slot has none of its own: only a library supplies it, with the tag's item it has most of
                // (shared with every other slot using that item)
                ItemStack most = library == null ? ItemStack.EMPTY
                        : chosen.computeIfAbsent(tag.get(), id -> library.mostOf(CraftingContents.tagKey(id)));
                if (most.isEmpty())
                {
                    count = 0;
                    continue;
                }
                share(shared, most, true, 0);
                continue;
            }
            ItemStack one = contents.one(slot);
            if (one.isEmpty()) continue;
            if (!fluidBucket(one).isEmpty())
            {
                count = Math.min(count, fluidBuckets(one));
                continue;
            }
            ItemStack leftover = match.leftovers().get(slot);
            if (staysPut(one, leftover)) continue;
            int amount = contents.amount(slot);
            // A tool that wears as it's used (the leftover is itself, a little more worn): its durability left
            if (amount == 1 && !leftover.isEmpty() && ItemStack.isSameItem(one, leftover))
            {
                if (one.isDamageableItem()) count = Math.min(count, one.getMaxDamage() - one.getDamageValue());
                continue;
            }
            // What the slot gives on its own: all but the last of a stack, or its one unstackable item
            long own = one.getMaxStackSize() > 1 ? amount - 1 : 1;
            if (library == null)
            {
                count = Math.min(count, own);
                continue;
            }
            // With a library: slots using the same item share what the library has of it (8 plank slots and 82 planks
            // in the library are 10 crafts, not 82). Stackables and containers (buckets, bottles) match exactly; tools as any
            // one of that tool (LibraryDeposit#matches: any wear, enchanted or not).
            boolean exact = one.getMaxStackSize() > 1 || !leftover.isEmpty() || LibraryDeposit.isFluidBucket(one);
            share(shared, one, exact, own);
        }
        for (Shared group : shared)
        {
            count = Math.min(count, crafts(group.own(), library.countMatching(group.item(), group.exact()), count));
        }
        return (int) Math.max(0, count);
    }

    // Slots using one item (a record: a small value class with its fields, constructor and getters written by Java)
    private record Shared(ItemStack item, boolean exact, List<Long> own) {}

    // Adds a slot (its own supply `own`) to the group using its item, starting one if there's none yet
    private static void share(List<Shared> shared, ItemStack one, boolean exact, long own)
    {
        Shared group = null;
        for (Shared each : shared)
        {
            if (each.exact() == exact && LibraryDeposit.matches(ItemResource.of(one), each.item(), exact)) group = each;
        }
        if (group == null)
        {
            group = new Shared(one, exact, new ArrayList<>());
            shared.add(group);
        }
        group.own().add(own);
    }

    // The most crafts (at most `max`) when each slot first uses its own supply and then takes one from the shared
    // `library` amount per craft: c crafts need the sum of (c - own) over the slots that have run out. Binary search:
    // halve the range each step until the largest c that fits is found.
    private static long crafts(List<Long> own, long library, long max)
    {
        long low = 0, high = max;
        while (low < high)
        {
            long mid = (low + high + 1) / 2;
            long needed = 0;
            for (long slot : own) needed += Math.max(0, mid - slot);
            if (needed <= library) low = mid;
            else high = mid - 1;
        }
        return low;
    }

    // A leftover that is the very same item as what was used: nothing changes in that slot
    private static boolean staysPut(ItemStack used, ItemStack leftover)
    {
        return !leftover.isEmpty() && ItemStack.isSameItemSameComponents(used, leftover);
    }

    // ---- Crafting several times (sneak + left-click: up to a stack of the result) ----

    // results: each craft's result; times: how many crafts happened (0: none, then the contents are unchanged)
    public record CraftedMany(CraftingContents contents, List<ItemStack> results, List<ItemStack> leftovers, int times) {}

    // Crafts until `maxItems` of the result are made (or it stops: something ran out, the recipe changed)
    public static CraftedMany craftUpTo(ServerLevel level, CraftingContents contents, @Nullable LibraryControllerBlockEntity library,
                                        BlockPos at, int maxItems)
    {
        CraftingContents current = contents;
        List<ItemStack> results = new ArrayList<>();
        List<ItemStack> leftovers = new ArrayList<>();
        int made = 0, times = 0;
        ItemStack first = ItemStack.EMPTY;
        // At most 64 crafts, so a recipe making nothing much can't loop for long
        while (made < maxItems && times < 64)
        {
            Crafted crafted = craft(level, current, library, at);
            if (crafted == null) break;
            if (!first.isEmpty() && !ItemStack.isSameItemSameComponents(first, crafted.result())) break;
            if (first.isEmpty()) first = crafted.result();
            current = crafted.contents();
            results.add(crafted.result());
            leftovers.addAll(crafted.leftovers());
            made += crafted.result().getCount();
            times++;
        }
        return new CraftedMany(current, results, leftovers, times);
    }

    // One craft by a Crafting Book shelved in a library, with everything made going into that library: the result and
    // the recipe's leftovers (empty buckets...). What the library can't take drops above `at` (the block that asked:
    // the Storage Crafter). Returns whether it crafted. The book's slots are topped up from the library as on a lectern.
    public static boolean craftIntoLibrary(ServerLevel level, LibraryControllerBlockEntity library, BookcaseBlockEntity shelf, int slot, BlockPos at)
    {
        ItemStack book = shelf.getBook(slot);
        if (!(book.getItem() instanceof CraftingBookItem)) return false;
        CraftedMany crafted = craftUpTo(level, CraftingBookItem.contents(book), library, at, 1);
        if (crafted.times() <= 0) return false;
        CraftingBookItem.setContents(book, crafted.contents(), level);
        // The Bookcase saves and tells clients (lecterns showing the book catch up on their next refresh)
        shelf.bookUpdated(slot);
        List<ItemStack> made = new ArrayList<>(crafted.leftovers());
        made.addAll(crafted.results());
        for (ItemStack stack : made)
        {
            ItemStack rest = LibraryDeposit.store(library, stack, at);
            if (!rest.isEmpty()) Containers.dropItemStack(level, at.getX() + 0.5, at.getY() + 1.1, at.getZ() + 0.5, rest);
        }
        return true;
    }

    // How many of the result one sneak + left-click aims for: a stack of it (one craft for unstackable results)
    public static int stackOf(CraftingContents contents)
    {
        ItemStack result = contents.resultStack();
        return result.isEmpty() ? 1 : result.getMaxStackSize();
    }

    // ---- Crafting once ----

    // contents: the book's contents after the craft; result: what was made; leftovers: what the recipe left that
    // doesn't stay in the book (empty buckets...), to go to the player or (on a lectern) the library
    public record Crafted(CraftingContents contents, ItemStack result, List<ItemStack> leftovers) {}

    // Crafts once, or returns null (no recipe, something ran out, or the library hasn't what it needs).
    // library: the lectern's library (null for a book on the ground); `at`: where library items come out (costs).
    // The returned contents haven't been refreshed: the caller saves them through its usual setter, which does.
    public static @Nullable Crafted craft(ServerLevel level, CraftingContents contents, @Nullable LibraryControllerBlockEntity library, BlockPos at)
    {
        // Tag slots hold nothing: only a library can fill them
        if (library == null && !contents.tags().isEmpty()) return null;
        List<ItemStack> grid = recipeGrid(contents, library);
        Match match = match(level, grid, contents.recipe());
        if (match == null) return null;
        // Books of Fluids first: each in a root transaction of its own, before the library's (below) opens
        CraftingContents after = contents;
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            if (contents.isTag(slot)) continue;
            ItemStack one = contents.one(slot);
            if (one.isEmpty() || fluidBucket(one).isEmpty()) continue;
            after = after.withSlot(slot, ItemResource.of(drained(one)), contents.amount(slot));
        }
        List<ItemStack> leftovers = new ArrayList<>();
        // try-with-resources: the transaction closes (and is undone unless committed) however the block is left
        try (Transaction transaction = Transaction.openRoot())
        {
            for (int slot = 0; slot < CraftingContents.SIZE; slot++)
            {
                // A tag slot: one of the library's most plentiful item of the tag (what the recipe was matched with);
                // anything the recipe leaves goes out with the result (to the library)
                if (contents.isTag(slot))
                {
                    ItemStack used = grid.get(slot);
                    if (used.isEmpty() || LibraryDeposit.take(library, used, 1, true, at, transaction).isEmpty()) return null;
                    ItemStack left = match.leftovers().get(slot);
                    if (!left.isEmpty()) leftovers.add(left.copy());
                    continue;
                }
                ItemStack one = contents.one(slot);
                if (one.isEmpty() || !fluidBucket(one).isEmpty()) continue;
                ItemStack leftover = match.leftovers().get(slot);
                int amount = contents.amount(slot);
                ItemResource resource = contents.slot(slot).resource();
                if (staysPut(one, leftover)) continue;
                // A worn tool (or anything turned into another form of itself) as the last one: it takes the slot
                if (!leftover.isEmpty() && amount == 1 && ItemStack.isSameItem(one, leftover))
                {
                    after = after.withSlot(slot, ItemResource.of(leftover), 1);
                    continue;
                }
                if (!leftover.isEmpty()) leftovers.add(leftover.copy());
                if (one.getMaxStackSize() > 1)
                {
                    if (amount > 1)
                    {
                        after = after.withSlot(slot, resource, amount - 1);
                        continue;
                    }
                    // The last of a stack: only on a lectern, from the library (the slot keeps its one)
                    if (library == null || LibraryDeposit.take(library, one, 1, true, at, transaction).isEmpty()) return null;
                    continue;
                }
                // Unstackable and used up
                after = after.withSlot(slot, ItemResource.EMPTY, 0);
                if (library == null) continue;
                // Leftovers go to the library first (an empty bucket helps fill the next bucket)
                if (!leftover.isEmpty())
                {
                    int stored = LibraryDeposit.insertItems(library, leftover, at, transaction);
                    if (stored >= leftover.getCount()) leftovers.removeLast();
                }
                boolean container = !leftover.isEmpty() || LibraryDeposit.isFluidBucket(one);
                // A container (bucket, bottle) must be refilled exactly; a tool is replaced by one like it, if any
                List<ItemStack> refill = LibraryDeposit.take(library, one, 1, container, at, transaction);
                if (refill.isEmpty())
                {
                    if (container) return null;
                    continue;
                }
                ItemStack replacement = refill.getFirst();
                after = after.withSlot(slot, ItemResource.of(replacement), replacement.getCount());
            }
            transaction.commit();
        }
        return new Crafted(after, match.result().copy(), leftovers);
    }
}
