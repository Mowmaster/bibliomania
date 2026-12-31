package com.mowmaster.bibliomania.Blocks.Lectern;

import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookCrafting;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookItem;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingContents;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import com.mowmaster.bibliomania.Atlas.AtlasItem;
import com.mowmaster.bibliomania.Blocks.Library.LibraryCosts;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import net.minecraft.core.component.DataComponents;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLink;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.entity.player.Player;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.display.ISpinningItemHolder;
import com.mowmaster.mowlib.paging.IPageHolder;
import com.mowmaster.mowlib.paging.IPagedStorageItem;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.tint.CBTintBlockEntity;
import com.mowmaster.mowlib.tint.CBTintData;
import com.mowmaster.mowlib.tint.ITintHolder;
import com.mowmaster.mowlib.transport.TransportTypes;
import com.mowmaster.mowlib.workcard.IWorkCard;
import com.mowmaster.mowlib.workcard.IWorkCardHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.EntityBlock;
import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Bookcase.ShelvedBook;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// A placed Reading Lectern: a window onto the Bookcases its work card points at.
// - Linked cases: the card's positions within RANGE that hold a Bookcase, in the card's order (rescanned every few
//   seconds and whenever the card changes; positions only, never saved).
// - Pages: every page of every book in the linked cases, in order: case by case, slot by slot, and for item books each
//   of their pages; any other book is one page of its own (the lectern then acts as that book: LecternActions).
//   No sorting and no merging: the n-th page is simply the n-th slot. The open page number is saved.
// - Only the server walks the cases. Clients get the open page's item, its amount and its book, and the page count:
//   enough to draw it (MowLib's spinning item) and for the Reading Goggles, whatever the size of the library.
public class ReadingLecternBlockEntity extends CBSyncedBlockEntity implements ITintHolder, IWorkCardHolder, IPageHolder, ISpinningItemHolder, LibraryMember
{
    // How far (each way) the work card's positions may be
    public static final int RANGE = 16;
    // How often the card's positions are looked through again, and the open page re-read, in ticks
    private static final int RESCAN_TICKS = 100;
    private static final int REFRESH_TICKS = 10;

    private static final String TAG_CARD = "card";
    private static final String TAG_PAGE = "page";
    private static final String TAG_PAGES = "pages";
    private static final String TAG_SHOWN = "shown";
    private static final String TAG_AMOUNT = "amount";
    private static final String TAG_BOOK = "book";
    private static final String TAG_BOOK_PAGE = "book_page";
    private static final String TAG_SELECTED_ITEM = "selected_item";
    private static final String TAG_SELECTED_TYPE = "selected_type";

    private final CBTintData tints;
    private final LibraryLink libraryLink = new LibraryLink(this::libraryChanged);
    private ItemStack card = ItemStack.EMPTY;
    private int page;
    // Server: the linked cases' positions
    private List<BlockPos> cases = List.of();
    private long nextScan;
    // Synced: the page count, and what the open page shows
    private int pageCount;
    private ItemStack shown = ItemStack.EMPTY;
    private int shownAmount;
    private ItemStack shownBook = ItemStack.EMPTY;
    private int shownBookPage = -1;
    // A type drawer's room in the library, or -1 (synced)
    private long shownCapacity = -1;

    public ReadingLecternBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.READING_LECTERN.get(), pos, state);
        this.tints = new CBTintData(this, 1);
    }

    // One page: a slot of a linked case, and the page of that book (-1: the whole book, for books that aren't pages
    // of items)
    public record Page(BookcaseBlockEntity shelf, int slot, int bookPage) {}

    // ---- Work card ----

    public ItemStack getCard()
    {
        return card;
    }

    public boolean hasCard()
    {
        return !card.isEmpty();
    }

    // Puts a card in (EMPTY takes it out); returns the card it held before
    public ItemStack swapCard(ItemStack newCard)
    {
        ItemStack old = card;
        card = newCard;
        nextScan = 0; // look through the new card's positions straight away
        if (level instanceof ServerLevel serverLevel) refresh(serverLevel, true);
        setChanged();
        return old;
    }

    @Override
    public int getMaxAreaSize()
    {
        return RANGE * 2;
    }

    // The cases it reads: in a library, the library's Bookcases (its own work card is ignored); otherwise the work
    // card's, in the card's order (those still there)
    public List<BookcaseBlockEntity> cases()
    {
        LibraryControllerBlockEntity library = library(level, worldPosition);
        if (library != null) return library.bookcases();
        List<BookcaseBlockEntity> found = new ArrayList<>();
        if (level == null) return found;
        for (BlockPos pos : cases)
        {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof BookcaseBlockEntity shelf) found.add(shelf);
        }
        return found;
    }

    private void rescan()
    {
        if (level == null || !(card.getItem() instanceof IWorkCard workCard))
        {
            cases = List.of();
            return;
        }
        // LinkedHashSet: no position twice, in the order they were added
        Set<BlockPos> found = new LinkedHashSet<>();
        for (BlockPos pos : workCard.getPositions(card, this, RANGE))
        {
            if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof BookcaseBlockEntity) found.add(pos.immutable());
        }
        cases = List.copyOf(found);
    }

    // ---- Pages ----

    // The pages a book shows on a lectern: an item book's pages that hold something (empty ones are skipped: items put
    // into the lectern still fill them; a Book of Death with nothing in it is skipped altogether), any other book as
    // one whole page (-1)
    private static List<Integer> shownPages(ItemStack book)
    {
        // An Atlas isn't read on a lectern: skipped
        if (book.isEmpty() || book.getItem() instanceof AtlasItem) return List.of();
        if (!(book.getItem() instanceof IPagedStorageItem paged)) return List.of(-1);
        PagedContents contents = paged.contents(book);
        List<Integer> pages = new ArrayList<>();
        for (int page = 0; page < contents.pages(); page++)
        {
            if (!contents.stack(page).isEmpty()) pages.add(page);
        }
        return pages;
    }

    private static int pagesOf(ItemStack book)
    {
        return shownPages(book).size();
    }

    private int countPages()
    {
        int total = 0;
        for (BookcaseBlockEntity shelf : cases())
        {
            for (int slot = 0; slot < BookcaseBlockEntity.SLOTS; slot++) total += pagesOf(shelf.getBook(slot));
        }
        return total;
    }

    // Page `index` (0-based), or null if there's no such page
    public @Nullable Page resolve(int index)
    {
        if (index < 0) return null;
        int remaining = index;
        for (BookcaseBlockEntity shelf : cases())
        {
            for (int slot = 0; slot < BookcaseBlockEntity.SLOTS; slot++)
            {
                List<Integer> pages = shownPages(shelf.getBook(slot));
                if (remaining < pages.size()) return new Page(shelf, slot, pages.get(remaining));
                remaining -= pages.size();
            }
        }
        return null;
    }

    // The page shown last: its Bookcase, slot and book page (not saved). Pages that appear or go before it (items
    // stored, a craft's result) move its number, so refresh finds it again by these. Cleared when the page is turned.
    private record Anchor(BlockPos shelf, int slot, int bookPage) {}

    private @Nullable Anchor anchor;

    // The anchored page's number now: that page, or (emptied) the next page of the same book, or its last; -1 if the
    // book is gone
    private int indexOf(Anchor at)
    {
        int index = 0;
        for (BookcaseBlockEntity shelf : cases())
        {
            for (int slot = 0; slot < BookcaseBlockEntity.SLOTS; slot++)
            {
                List<Integer> pages = shownPages(shelf.getBook(slot));
                if (slot == at.slot() && shelf.getBlockPos().equals(at.shelf()))
                {
                    if (pages.isEmpty()) return -1;
                    for (int i = 0; i < pages.size(); i++) if (pages.get(i) >= at.bookPage()) return index + i;
                    return index + pages.size() - 1;
                }
                index += pages.size();
            }
        }
        return -1;
    }

    // Server: the open page
    public @Nullable Page currentPage()
    {
        return resolve(page);
    }

    // ---- Card catalogs (server): what an open drawer asks for ----

    // shownBookPage when it shows a card catalog item from the whole library (-1 is a whole book, 0+ a book's page)
    public static final int WHOLE_LIBRARY = -2;

    // The item an open card catalog drawer picked, or null (then the lectern shows its page)
    private @Nullable ItemStack selectedItem;
    // How a drawer's item is matched: fuzzy (false, the default: at any damage) or exact. MowLib's Filter Tool
    // switches it (ReadingLecternBlock).
    private boolean exact;
    // Whether it had a redstone signal last time a neighbour changed (a pulse crafts once with a Crafting Book open)
    private boolean powered;

    // Records the signal; true when it has just come on
    public boolean signalRose(boolean now)
    {
        boolean rose = now && !powered;
        if (now != powered)
        {
            powered = now;
            setChanged();
        }
        return rose;
    }

    public boolean isExact()
    {
        return exact;
    }

    // Switches between fuzzy and exact; returns the new setting
    public boolean toggleExact()
    {
        exact = !exact;
        if (level instanceof ServerLevel serverLevel) refresh(serverLevel, true);
        else setChanged();
        return exact;
    }

    public void selectItem(ServerLevel level, ItemStack item)
    {
        selectedType = null;
        selectedItem = item.copyWithCount(1);
        refresh(level, true);
    }

    // A library-wide type drawer (Fluids, Experience, Energy) that's open, or null
    private @Nullable DrawerEntry selectedType;

    public void selectType(ServerLevel level, DrawerEntry entry)
    {
        selectedItem = null;
        selectedType = entry;
        refresh(level, true);
    }

    // Server: the open type drawer, if any (none while the library isn't there: the selection is kept for when it is)
    public @Nullable DrawerEntry typeSelection()
    {
        return selectedType != null && library(level, worldPosition) != null ? selectedType : null;
    }

    // Whether it shows a library-wide type (clients: from what was synced); then shownAmount and getShownCapacity()
    // are the library's total and room
    public boolean showsType()
    {
        return shownCapacity >= 0;
    }

    public long getShownCapacity()
    {
        return shownCapacity;
    }

    // Turns to a book (and leaves any card catalog item)
    public void showBook(ServerLevel level, BookcaseBlockEntity shelf, int slot)
    {
        selectedItem = null;
        selectedType = null;
        int index = 0;
        for (BookcaseBlockEntity each : cases())
        {
            for (int s = 0; s < BookcaseBlockEntity.SLOTS; s++)
            {
                if (each == shelf && s == slot)
                {
                    page = index;
                    anchor = null;
                    refresh(level, true);
                    return;
                }
                index += pagesOf(each.getBook(s));
            }
        }
        refresh(level, true);
    }

    public void clearSelection(ServerLevel level)
    {
        if (selectedItem == null && selectedType == null) return;
        selectedItem = null;
        selectedType = null;
        refresh(level, true);
    }

    // Whether the open page is a whole book (clients: from what was synced)
    public boolean showsWholeBook()
    {
        return shownBookPage == -1;
    }

    // Server: whether the open page is a whole book (the lectern then acts as that book)
    public boolean isBookOpen(ServerLevel level)
    {
        // A drawer's selection only counts while the library is there (it's kept, not used, without one)
        if ((selectedItem != null || selectedType != null) && library(level, worldPosition) != null) return false;
        Page current = currentPage();
        return current != null && current.bookPage() < 0;
    }

    // ---- IPageHolder: arrows and MowLib's page keys ----

    // MowLib's page keys call this (without saying who pressed them): if a sneaking player is looking at this
    // lectern, the open book's own pages turn instead (a Ledger's trades)
    @Override
    public void turnPage(int direction)
    {
        // A sneaking reader turns the open book's own pages (a Ledger's trades), sealed or not: not a setting
        if (level instanceof ServerLevel serverLevel && sneakingReader(serverLevel) && LecternActions.turnBookPage(serverLevel, direction, this)) return;
        // Sealed: it stays where it is
        if (isLocked()) return;
        IPageHolder.super.turnPage(direction);
    }

    private boolean sneakingReader(ServerLevel level)
    {
        for (Player player : level.players())
        {
            if (!player.isShiftKeyDown() || player.distanceToSqr(center()) > 64) continue;
            // pick: what the player's crosshair is on, worked out on the server (blocks only: false = no fluids)
            if (player.pick(player.blockInteractionRange(), 1f, false) instanceof BlockHitResult hit && hit.getBlockPos().equals(worldPosition)) return true;
        }
        return false;
    }

    private Vec3 center()
    {
        return new Vec3(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5);
    }

    @Override
    public int getPageCount()
    {
        return pageCount;
    }

    @Override
    public int getPage()
    {
        return page;
    }

    @Override
    public void setPage(int newPage)
    {
        // Turning a page leaves a card catalog item behind: back to the pages
        selectedItem = null;
        selectedType = null;
        page = pageCount <= 0 ? 0 : Math.floorMod(newPage, pageCount);
        // A page turned on purpose: show that number, not the page shown before
        anchor = null;
        setChanged();
        if (level instanceof ServerLevel serverLevel) refresh(serverLevel, true);
    }

    // ---- What the open page shows (synced) ----

    public ItemStack getShown()
    {
        return shown;
    }

    public int getShownAmount()
    {
        return shownAmount;
    }

    // The book the open page is in (or is)
    public ItemStack getShownBook()
    {
        return shownBook;
    }

    // The open page's page in its book, or -1 when the page is a whole book
    public int getShownBookPage()
    {
        return shownBookPage;
    }

    // The spinning item above the lectern (MowLib's SpinningItemRenderer): the page's item, or the book itself
    @Override
    public ItemStack getDisplayedItem()
    {
        return shown;
    }

    @Override
    public double getDisplayHeight()
    {
        return 1.25;
    }

    // ---- The open book, as placed (client) ----
    // A client-only copy of the open book's block entity (made from the book item, never added to the level), so the
    // lectern can draw the book the way it looks placed: its block model and its own renderer (crop, villager...).
    // Made again whenever the open book changes.

    private @Nullable BlockEntity displayBook;
    private ItemStack displayBookStack = ItemStack.EMPTY;

    // The open whole book as a placed block entity, or null (no book open, or a page of items)
    public @Nullable BlockEntity getDisplayBook()
    {
        // A whole book (-1) or a type drawer's library book (WHOLE_LIBRARY, see refresh) is drawn as a placed book
        if (level == null || (shownBookPage != -1 && !showsType()) || shownBook.isEmpty()) return null;
        if (displayBook != null && ItemStack.matches(displayBookStack, shownBook)) return displayBook;
        displayBookStack = shownBook.copy();
        displayBook = null;
        if (!(shownBook.getItem() instanceof BlockItem item) || !(item.getBlock() instanceof EntityBlock entityBlock)) return null;
        BlockState state = item.getBlock().defaultBlockState();
        if (state.hasProperty(BookBlock.FACING)) state = state.setValue(BookBlock.FACING, getBlockState().getValue(ReadingLecternBlock.FACING));
        if (state.hasProperty(BookBlock.THICKNESS) && shownBook.getItem() instanceof ShelvedBook shelved)
        {
            float fullness = shelved.shelfFullness(shownBook);
            if (fullness >= 0) state = state.setValue(BookBlock.THICKNESS, BookBlock.thicknessFor(fullness));
        }
        BlockEntity book = entityBlock.newBlockEntity(worldPosition, state);
        if (book == null) return null;
        book.setLevel(level);
        // The item's data components (its contents) onto the block entity, as when it's placed
        book.applyComponentsFromItemStack(shownBook);
        displayBook = book;
        return book;
    }

    // ---- Ticking and refreshing (server) ----

    public void serverTick(ServerLevel level)
    {
        long now = level.getGameTime();
        if (now >= nextScan)
        {
            nextScan = now + RESCAN_TICKS;
            rescan();
        }
        if (now % REFRESH_TICKS == 0) refresh(level, false);
    }

    // Counts the pages again and reads the open page; tells clients if anything they see changed (or `force`)
    public void refresh(ServerLevel level, boolean force)
    {
        int count = countPages();
        // A card catalog item: that item from the whole library, shown with a glint
        LibraryControllerBlockEntity library = library(level, worldPosition);
        // No library (yet: after loading, the controller may not have found its members again): the selection is kept,
        // and the lectern shows its page until the library is back
        // A type drawer: the library's total and room of that type (a fluid: of that fluid), its icon glinting
        if (selectedType != null && library != null && selectedType.transportType() != null)
        {
            ItemStack glinting = selectedType.icon().copyWithCount(1);
            glinting.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            long[] totals = library.typeTotals(selectedType.transportType(), selectedType.filter());
            int total = (int) Math.min(Integer.MAX_VALUE, totals[0]);
            // Drawn as one of the type's books, as full as the library is (see getDisplayBook)
            ItemStack book = library.typeDisplayBook(selectedType.transportType(), selectedType.filter(), totals);
            boolean changed = force || count != pageCount || total != shownAmount || totals[1] != shownCapacity
                    || shownBookPage != WHOLE_LIBRARY || !ItemStack.matches(glinting, shown) || !ItemStack.matches(book, shownBook);
            pageCount = count;
            shown = glinting;
            shownAmount = total;
            shownCapacity = totals[1];
            shownBook = book;
            shownBookPage = WHOLE_LIBRARY;
            if (changed)
            {
                setChanged();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            return;
        }
        shownCapacity = -1;
        if (selectedItem != null && library != null)
        {
            ItemStack glinting = selectedItem.copyWithCount(1);
            // ENCHANTMENT_GLINT_OVERRIDE: true always shimmers like an enchanted item
            glinting.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            int total = (int) Math.min(Integer.MAX_VALUE, library.countMatching(selectedItem, exact));
            boolean changed = force || count != pageCount || total != shownAmount || shownBookPage != WHOLE_LIBRARY
                    || !ItemStack.matches(glinting, shown);
            pageCount = count;
            shown = glinting;
            shownAmount = total;
            shownBook = ItemStack.EMPTY;
            shownBookPage = WHOLE_LIBRARY;
            if (changed)
            {
                setChanged();
                level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
            }
            return;
        }
        int open = count <= 0 ? 0 : Math.min(page, count - 1);
        // Stay on the same book page when pages before it come or go (items stored, a craft's result)
        if (anchor != null)
        {
            int kept = indexOf(anchor);
            if (kept >= 0) open = kept;
        }
        Page current = resolve(open);
        anchor = current == null ? null : new Anchor(current.shelf().getBlockPos(), current.slot(), current.bookPage());
        ItemStack newShown = ItemStack.EMPTY;
        int newAmount = 0;
        ItemStack newBook = ItemStack.EMPTY;
        int newBookPage = -1;
        if (current != null)
        {
            newBook = current.shelf().getBook(current.slot()).copy();
            newBookPage = current.bookPage();
            if (newBookPage < 0)
            {
                newShown = newBook.copyWithCount(1);
                newAmount = 1;
                // A Crafting Book shows what it makes (spinning above, as the open page's item), and how many times
                // it can be made counts what the library can top up with (on the shown copy only)
                CraftingContents crafting = CraftingBookItem.contents(newBook);
                ItemStack makes = crafting.resultStack();
                if (newBook.getItem() instanceof CraftingBookItem && !makes.isEmpty())
                {
                    newShown = makes.copyWithCount(1);
                    newAmount = makes.getCount();
                    int craftable = CraftingBookCrafting.craftableWith(level, crafting, library);
                    newBook.set(DataComponentRegistry.CRAFTING_CONTENTS.get(), crafting.withResult(makes, craftable, crafting.recipes()));
                }
            }
            else if (newBook.getItem() instanceof IPagedStorageItem paged)
            {
                PagedContents contents = paged.contents(newBook);
                ResourceStack<ItemResource> stack = contents.stack(newBookPage);
                newShown = stack.isEmpty() ? ItemStack.EMPTY : stack.resource().toStack(1);
                newAmount = stack.amount();
            }
        }
        boolean changed = force || count != pageCount || open != page || newAmount != shownAmount || newBookPage != shownBookPage
                || !ItemStack.matches(newShown, shown) || !ItemStack.matches(newBook, shownBook);
        pageCount = count;
        page = open;
        shown = newShown;
        shownAmount = newAmount;
        shownBook = newBook;
        shownBookPage = newBookPage;
        if (changed)
        {
            setChanged();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    // ---- Items in and out ----

    // Puts as much of `stack` as fits into the linked cases' item books (case by case, first book first), taking it
    // from the stack; returns how many went in
    public int store(ItemStack stack)
    {
        if (stack.isEmpty()) return 0;
        int stored = 0;
        for (BookcaseBlockEntity shelf : cases())
        {
            ResourceHandler<ItemResource> items = shelf.handler(TransportTypes.ITEMS.get());
            if (items == null) continue;
            // try-with-resources: the transaction closes at the end of the block, and only counts if committed
            try (Transaction transaction = Transaction.openRoot())
            {
                int inserted = items.insert(ItemResource.of(stack), stack.getCount() - stored, transaction);
                // In a library it's paid for (LibraryCosts): if the library can't pay, nothing goes in
                LibraryControllerBlockEntity library = level == null ? null : library(level, worldPosition);
                if (inserted > 0 && library != null
                        && !library.payFor(LibraryCosts.Operation.INSERT, TransportTypes.ITEMS.get(), ItemResource.of(stack), inserted, worldPosition, transaction)) break;
                stored += inserted;
                transaction.commit();
            }
            if (stored >= stack.getCount()) break;
        }
        stack.shrink(stored);
        if (stored > 0 && level instanceof ServerLevel serverLevel) refresh(serverLevel, false);
        return stored;
    }

    // Takes up to `amount` (no more than a stack) from the open page, if it's a page of items
    public ItemStack take(int amount)
    {
        // A card catalog item: from anywhere in the library
        LibraryControllerBlockEntity library = level instanceof ServerLevel ? library(level, worldPosition) : null;
        if (selectedItem != null && library != null)
        {
            // The real item taken (fuzzy: possibly a worn one)
            ItemStack taken = library.extractMatching(selectedItem, Math.min(amount, selectedItem.getMaxStackSize()), exact, worldPosition);
            if (level instanceof ServerLevel serverLevel) refresh(serverLevel, false);
            return taken;
        }
        Page current = currentPage();
        if (current == null || current.bookPage() < 0) return ItemStack.EMPTY;
        ResourceHandler<ItemResource> items = current.shelf().bookHandler(current.slot(), TransportTypes.ITEMS.get());
        if (items == null || current.bookPage() >= items.size()) return ItemStack.EMPTY;
        ItemResource resource = items.getResource(current.bookPage());
        if (resource.isEmpty()) return ItemStack.EMPTY;
        int extracted;
        try (Transaction transaction = Transaction.openRoot())
        {
            extracted = items.extract(current.bookPage(), resource, Math.min(amount, resource.toStack(1).getMaxStackSize()), transaction);
            // In a library it's paid for (LibraryCosts): if the library can't pay, nothing comes out
            LibraryControllerBlockEntity paying = level == null ? null : library(level, worldPosition);
            if (extracted > 0 && paying != null
                    && !paying.payFor(LibraryCosts.Operation.EXTRACT, TransportTypes.ITEMS.get(), resource, extracted, worldPosition, transaction)) extracted = 0;
            else transaction.commit();
        }
        if (level instanceof ServerLevel serverLevel) refresh(serverLevel, false);
        return extracted > 0 ? resource.toStack(extracted) : ItemStack.EMPTY;
    }


    // ---- Library (LibraryMember: which library it's in, and the Librarian's Seal lock) ----

    @Override public @Nullable BlockPos getLibrary() { return libraryLink.library(); }
    @Override public void setLibrary(@Nullable BlockPos controller) { libraryLink.setLibrary(controller); }
    @Override public boolean isLocked() { return libraryLink.locked(); }
    // Sealing also changes the block (ReadingLecternBlock.LOCKED: the model without arrows)
    @Override
    public void setLocked(boolean locked)
    {
        libraryLink.setLocked(locked);
        if (level != null && !level.isClientSide() && getBlockState().hasProperty(ReadingLecternBlock.LOCKED)
                && getBlockState().getValue(ReadingLecternBlock.LOCKED) != locked)
        {
            level.setBlock(worldPosition, getBlockState().setValue(ReadingLecternBlock.LOCKED, locked), Block.UPDATE_ALL);
        }
    }

    // Saved, and clients told (the Reading Goggles show it)
    private void libraryChanged()
    {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- Colour ----

    @Override public int getColor(int region) { return tints.getColor(region); }
    @Override public void setColor(int region, int color) { tints.setColor(region, color); }
    @Override public int getTint(int tintIndex) { return tints.getTint(tintIndex); }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components)
    {
        super.applyImplicitComponents(components);
        tints.applyItemColor(components, 0);
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components)
    {
        super.collectImplicitComponents(components);
        tints.collectItemColor(components);
    }

    // Broken: the work card drops
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        if (level != null && !card.isEmpty()) Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), card.copy());
    }

    // ---- Saving and syncing ----
    // ValueOutput#store / ValueInput#read save any value with a Codec (ItemStack.OPTIONAL_CODEC allows empty stacks)

    @Override
    protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        output.store(TAG_CARD, ItemStack.OPTIONAL_CODEC, card);
        output.putInt(TAG_PAGE, page);
        output.putInt(TAG_PAGES, pageCount);
        output.store(TAG_SHOWN, ItemStack.OPTIONAL_CODEC, shown);
        output.putInt(TAG_AMOUNT, shownAmount);
        output.store(TAG_BOOK, ItemStack.OPTIONAL_CODEC, shownBook);
        output.putInt(TAG_BOOK_PAGE, shownBookPage);
        output.putLong("capacity", shownCapacity);
        output.putBoolean("exact", exact);
        output.putBoolean("powered", powered);
        // The open drawer's selection (so a sealed lectern keeps it): only saved when there is one
        if (selectedItem != null) output.store(TAG_SELECTED_ITEM, ItemStack.CODEC, selectedItem);
        if (selectedType != null) output.store(TAG_SELECTED_TYPE, DrawerEntry.CODEC, selectedType);
        tints.save(output);
        libraryLink.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        card = input.read(TAG_CARD, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        page = input.getIntOr(TAG_PAGE, 0);
        pageCount = input.getIntOr(TAG_PAGES, 0);
        shown = input.read(TAG_SHOWN, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        shownAmount = input.getIntOr(TAG_AMOUNT, 0);
        shownBook = input.read(TAG_BOOK, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
        shownBookPage = input.getIntOr(TAG_BOOK_PAGE, -1);
        shownCapacity = input.getLongOr("capacity", -1L);
        exact = input.getBooleanOr("exact", false);
        powered = input.getBooleanOr("powered", false);
        // read gives an Optional: orElse(null) when it wasn't saved
        selectedItem = input.read(TAG_SELECTED_ITEM, ItemStack.CODEC).orElse(null);
        selectedType = input.read(TAG_SELECTED_TYPE, DrawerEntry.CODEC).orElse(null);
        libraryLink.load(input);
        // Only re-mesh the chunk on clients when the colour really changed (pages change often)
        if (level == null || !level.isClientSide() || input.getIntOr("color", CBTintBlockEntity.UNDYED) != tints.getColor(0))
        {
            tints.load(input);
        }
    }

}
