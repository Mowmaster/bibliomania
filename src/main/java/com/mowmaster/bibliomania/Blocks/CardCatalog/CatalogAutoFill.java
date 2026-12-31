package com.mowmaster.bibliomania.Blocks.CardCatalog;

import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.CompactingBook.CompactingBookItem;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.MassBook.MassBookItem;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookItem;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.paging.IPagedStorageItem;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jetbrains.annotations.Nullable;

import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

// Card Catalogs that fill themselves (switched on and off with the CopyPasta Tool: sneak + right-click the catalog).
// Every couple of seconds, a library with such a catalog looks at what it holds:
// - a catalog filling itself with items: any kind of item the library didn't hold at the last look, and that no catalog
//   of the library shows yet (item-like), gets the first empty drawer of the first such catalog (in walk order)
// - a catalog filling itself with books of one type (switched on with such a book in the offhand): any book of that type
//   newly on the library's Bookcases, and in no drawer yet, gets a book drawer (as if clicked on with the book) in the
//   first such catalog with room
// What the library held at the last look is only kept while the server runs (Memory, on the controller): after loading
// (or when the first catalog is switched on), the first look only takes note, so a library already full of things
// doesn't flood its catalogs.
public final class CatalogAutoFill
{
    private CatalogAutoFill() {}

    private static final int LOOK_TICKS = 40;

    // What a library held at the last look: its kinds of item (null: not looked yet), and per book type the books
    // of that type on its shelves (by book id, or shelf and slot for a book without one)
    public static final class Memory
    {
        @Nullable Set<ItemResource> items;
        final Map<Identifier, Set<String>> books = new HashMap<>();

        void clear()
        {
            items = null;
            books.clear();
        }
    }

    // The book type a catalog fills itself with when switched on with `offhand` in the offhand: a book block's item that
    // isn't a storage book (item books, Mass and Compacting Books, Books of Fluids...); empty for anything else (then:
    // new items)
    public static Optional<Identifier> bookType(ItemStack offhand)
    {
        Item item = offhand.getItem();
        if (!(item instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof BookBlock)) return Optional.empty();
        if (item instanceof IPagedStorageItem || item instanceof StorageBookItem || item instanceof MassBookItem || item instanceof CompactingBookItem)
        {
            return Optional.empty();
        }
        return Optional.of(BuiltInRegistries.ITEM.getKey(item));
    }

    // From the Library Controller's tick
    public static void tick(ServerLevel level, LibraryControllerBlockEntity library)
    {
        if (Math.floorMod(level.getGameTime() + library.getBlockPos().asLong(), LOOK_TICKS) != 0) return;
        Memory memory = library.autoFillMemory;
        List<CardCatalogBlockEntity> catalogs = library.catalogs();
        List<CardCatalogBlockEntity> filling = catalogs.stream().filter(CardCatalogBlockEntity::autoFills).toList();
        if (filling.isEmpty())
        {
            memory.clear();
            return;
        }
        if (filling.stream().anyMatch(catalog -> catalog.autoFillBook().isEmpty())) items(library, memory, catalogs, filling);
        else memory.items = null;
        Set<Identifier> types = new LinkedHashSet<>();
        for (CardCatalogBlockEntity catalog : filling) catalog.autoFillBook().ifPresent(types::add);
        memory.books.keySet().retainAll(types);
        for (Identifier type : types) books(library, memory, catalogs, filling, type);
    }

    private static void items(LibraryControllerBlockEntity library, Memory memory, List<CardCatalogBlockEntity> catalogs,
                              List<CardCatalogBlockEntity> filling)
    {
        Set<ItemResource> now = library.itemKinds();
        if (memory.items != null)
        {
            for (ItemResource kind : now)
            {
                if (memory.items.contains(kind)) continue;
                ItemStack item = kind.toStack(1);
                if (catalogs.stream().anyMatch(catalog -> catalog.shows(item))) continue;
                for (CardCatalogBlockEntity catalog : filling)
                {
                    if (catalog.autoFillBook().isEmpty() && catalog.fillFirstEmpty(DrawerEntry.ofItem(item))) break;
                }
            }
        }
        memory.items = now;
    }

    private static void books(LibraryControllerBlockEntity library, Memory memory, List<CardCatalogBlockEntity> catalogs,
                              List<CardCatalogBlockEntity> filling, Identifier type)
    {
        Item item = BuiltInRegistries.ITEM.getValue(type);
        Set<String> before = memory.books.get(type);
        for (BookcaseBlockEntity shelf : library.bookcases())
        {
            for (int slot = 0; slot < BookcaseBlockEntity.SLOTS; slot++)
            {
                ItemStack book = shelf.getBook(slot);
                if (before == null || !book.is(item) || before.contains(key(book, shelf, slot))) continue;
                UUID id = book.get(DataComponentRegistry.BOOK_ID.get());
                if (id != null && catalogs.stream().anyMatch(catalog -> catalog.showsBook(id))) continue;
                CardCatalogBlockEntity target = null;
                for (CardCatalogBlockEntity catalog : filling)
                {
                    if (target == null && catalog.autoFillBook().filter(type::equals).isPresent() && catalog.firstEmpty() >= 0) target = catalog;
                }
                if (target == null) continue;
                // The drawer a click with the book makes (and the book's id, given now if it has none: saved on the shelf)
                DrawerEntry drawer = DrawerEntry.from(book);
                if (drawer == null) continue;
                shelf.bookUpdated(slot);
                target.fillFirstEmpty(drawer);
            }
        }
        // Taken note of after any ids were given, so a book that just got one isn't new next time
        Set<String> now = new LinkedHashSet<>();
        for (BookcaseBlockEntity shelf : library.bookcases())
        {
            for (int slot = 0; slot < BookcaseBlockEntity.SLOTS; slot++)
            {
                ItemStack book = shelf.getBook(slot);
                if (book.is(item)) now.add(key(book, shelf, slot));
            }
        }
        memory.books.put(type, now);
    }

    // A book as told apart from one look to the next: its id, or (none yet) where it stands
    private static String key(ItemStack book, BookcaseBlockEntity shelf, int slot)
    {
        UUID id = book.get(DataComponentRegistry.BOOK_ID.get());
        return id != null ? id.toString() : shelf.getBlockPos().asLong() + ":" + slot;
    }
}
