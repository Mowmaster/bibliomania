package com.mowmaster.bibliomania.api;

import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

// For another mod's own book (any book block's item that isn't a storage book: a Bestiary of its own...): implemented
// on its item class, it says how a Card Catalog drawer set with that book looks. The drawer is for that one book (found
// in the library by its bibliomania:book_id, given to the book when the drawer is set); opening it turns the library's
// Reading Lecterns to it. Without this, the drawer just shows the book. A storage book uses CatalogType instead.
public interface CatalogBook
{
    // The drawer's look for this book (the filter is not used here), or null for the plain one
    @Nullable CatalogLook catalogLook(ItemStack book);
}
