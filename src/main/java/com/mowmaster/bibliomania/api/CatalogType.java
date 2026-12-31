package com.mowmaster.bibliomania.api;

import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.resource.Resource;
import org.jetbrains.annotations.Nullable;

// Card Catalog drawers for storage books of another mod's transport type (registered with
// BibliomaniaApi#registerCatalogType). A drawer set with such a book is for that type across the whole library, as a
// Book of Fluids' drawer is: the library's Reading Lecterns show its total and room, and use the type's books' own
// actions. Bibliomania does fluids itself (a drawer for the fluid in the book); this lets another type do the same.
// <R>: the type's resource (MowLib TransportType<R>).
public interface CatalogType<R extends Resource>
{
    // The look of a drawer set with `book` (a storage book of this type, as it's clicked on the drawer), or null for
    // Bibliomania's own: the whole type, looking like the book. Give a filter to make the drawer about one resource
    // (the one in the book, as for fluids).
    @Nullable CatalogLook look(ItemStack book);

    // The resource a drawer counts, from the filter id its look gave; null: the whole type (also for an id that no
    // longer means anything)
    @Nullable R resource(Identifier filter);
}
