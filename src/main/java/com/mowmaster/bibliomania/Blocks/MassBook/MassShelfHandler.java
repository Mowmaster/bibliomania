package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mowmaster.mowlib.filter.HeldFilters;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ItemAccessResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;

// A Mass Book's variants as an item handler while it's on a Bookcase (and so in the library): one index per variant
// (MassContents.MAX_VARIANTS of them; NeoForge's CombinedResourceHandler needs a size that never changes), all
// sharing the book's capacity. A variant goes in at its own index, or at an empty one when the book doesn't have it
// yet, and only the book's own kind of item (and what its filter allows).
// ItemAccessResourceHandler (NeoForge) does the inserting and extracting, as for PagedShelfHandler; update returns the
// book with the changed contents, which the ItemAccess swaps in within the transaction.
public class MassShelfHandler extends ItemAccessResourceHandler<ItemResource>
{
    private final MassBookItem book;
    // The book item this was made for (a different book swapped into the space is never read as this one)
    private final Item bookItem;

    public MassShelfHandler(ItemAccess access, MassBookItem book)
    {
        super(access, MassContents.MAX_VARIANTS);
        this.book = book;
        this.bookItem = access.getResource().getItem();
    }

    private MassContents contents(ItemResource bookResource)
    {
        return bookResource.is(bookItem) ? MassBookItem.contents(bookResource.toStack(1)) : MassContents.EMPTY;
    }

    @Override
    protected ItemResource getResourceFrom(ItemResource bookResource, int index)
    {
        return contents(bookResource).stack(index).resource();
    }

    @Override
    protected int getAmountFrom(ItemResource bookResource, int index)
    {
        return contents(bookResource).amount(index);
    }

    // What this index can hold: the book's free space plus what's already here
    @Override
    protected int getCapacity(int index, ItemResource resource)
    {
        ItemStack self = itemAccess.getResource().toStack(1);
        MassContents contents = contents(itemAccess.getResource());
        long room = book.capacity(self) - contents.total() + contents.amount(index);
        return (int) Math.max(0, Math.min(Integer.MAX_VALUE, room));
    }

    // Its own kind, not already kept at another index, not a book, and what the filter allows
    @Override
    public boolean isValid(int index, ItemResource resource)
    {
        if (!itemAccess.getResource().is(bookItem)) return false;
        MassContents contents = contents(itemAccess.getResource());
        if (!contents.sameKind(resource) || !MassBookBlock.storable(resource)) return false;
        int existing = contents.indexOf(resource);
        if (existing >= 0 && existing != index) return false;
        return HeldFilters.holderAllows(itemAccess.getResource().toStack(1), resource);
    }

    @Override
    protected ItemResource update(ItemResource bookResource, int index, ItemResource resource, int amount)
    {
        if (!bookResource.is(bookItem)) return ItemResource.EMPTY;
        MassContents changed = contents(bookResource).with(index, resource, amount);
        return bookResource.with(com.mowmaster.bibliomania.Items.DataComponentRegistry.MASS_CONTENTS.get(), changed);
    }
}
