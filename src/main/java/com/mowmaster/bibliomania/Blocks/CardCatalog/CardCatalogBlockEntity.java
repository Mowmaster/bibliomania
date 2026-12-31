package com.mowmaster.bibliomania.Blocks.CardCatalog;

import java.util.UUID;
import java.util.Optional;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.resources.Identifier;
import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLink;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.tint.CBTintBlockEntity;
import com.mowmaster.mowlib.tint.CBTintData;
import com.mowmaster.mowlib.tint.ITintHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// A placed Card Catalog: what each drawer is set to (DrawerEntry, or nothing), which drawers point at things the
// library doesn't have (drawn "cancelled", and won't open), the colours (region 0 the case, 1-16 each drawer), and its
// library link and lock. Which drawer is open is the block state (CardCatalogBlock.OPEN).
// Every CHECK_TICKS the server checks each set drawer against the library and tells clients if that changed.
public class CardCatalogBlockEntity extends CBSyncedBlockEntity implements ITintHolder, LibraryMember
{
    public static final int MAX_DRAWERS = 16;
    private static final int CHECK_TICKS = 40;
    private static final String TAG_DRAWERS = "drawers";
    private static final String TAG_MISSING = "missing";
    private static final String TAG_STOCK = "stock";
    private static final String TAG_AUTO_FILL = "auto_fill";
    private static final String TAG_AUTO_FILL_BOOK = "auto_fill_book";

    private final DrawerEntry[] drawers = new DrawerEntry[MAX_DRAWERS];
    // Bit n: drawer n's item or book isn't in the library
    private int missing;
    // Each drawer's stock in the library, worked out with the check below and synced (the reading HUD's label shows the
    // hovered drawer's): an item drawer's count, a type drawer's amount; -1 for book and trade drawers (or unknown)
    private final long[] stock = new long[MAX_DRAWERS];
    // Filling itself (CatalogAutoFill): items new to the library get its first empty drawer; with a book type, new books
    // of that type instead (the book item's id)
    private boolean autoFill;
    private Optional<Identifier> autoFillBook = Optional.empty();
    private final CBTintData tints;
    private final LibraryLink libraryLink = new LibraryLink(this::sync);

    public CardCatalogBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.CARD_CATALOG.get(), pos, state);
        this.tints = new CBTintData(this, MAX_DRAWERS + 1);
        java.util.Arrays.fill(stock, -1);
    }

    public int size()
    {
        return getBlockState().getBlock() instanceof CardCatalogBlock block ? block.size() : 1;
    }

    // ---- Drawers ----

    public @Nullable DrawerEntry drawer(int drawer)
    {
        return drawer >= 0 && drawer < MAX_DRAWERS ? drawers[drawer] : null;
    }

    public void setDrawer(int drawer, @Nullable DrawerEntry entry)
    {
        if (drawer < 0 || drawer >= MAX_DRAWERS) return;
        drawers[drawer] = entry;
        if (level instanceof ServerLevel serverLevel) check(serverLevel);
        sync();
    }

    // Whether the drawer's item or book is missing from the library (or there's no library)
    public boolean isMissing(int drawer)
    {
        return (missing & (1 << drawer)) != 0;
    }

    // ---- Filling drawers ----

    // Fills the empty drawers, in order, with `items` (one drawer each, passing over items a drawer here already shows,
    // item-like); returns how many it set
    public int fillEmpty(List<ItemStack> items)
    {
        int set = 0;
        java.util.Iterator<ItemStack> next = items.iterator();
        for (int drawer = 0; drawer < size() && next.hasNext(); drawer++)
        {
            if (drawers[drawer] != null) continue;
            ItemStack item = ItemStack.EMPTY;
            while (next.hasNext() && item.isEmpty())
            {
                ItemStack candidate = next.next();
                if (!candidate.isEmpty() && !shows(candidate)) item = candidate;
            }
            if (item.isEmpty()) break;
            drawers[drawer] = DrawerEntry.ofItem(item);
            set++;
        }
        if (set > 0) changedDrawers();
        return set;
    }

    // Puts the entry in the first empty drawer; false if there's none
    public boolean fillFirstEmpty(DrawerEntry entry)
    {
        int drawer = firstEmpty();
        if (drawer < 0) return false;
        drawers[drawer] = entry;
        changedDrawers();
        return true;
    }

    // The first empty drawer, or -1
    public int firstEmpty()
    {
        for (int drawer = 0; drawer < size(); drawer++) if (drawers[drawer] == null) return drawer;
        return -1;
    }

    // Whether an item drawer here shows the item (item-like: a tool at any wear or enchantments)
    public boolean shows(ItemStack item)
    {
        for (int drawer = 0; drawer < size(); drawer++)
        {
            DrawerEntry entry = drawers[drawer];
            if (entry != null && entry.kind() == DrawerEntry.Kind.ITEM && LibraryDeposit.matches(ItemResource.of(item), entry.icon(), false)) return true;
        }
        return false;
    }

    // Whether a drawer here is for the book with this id
    public boolean showsBook(UUID book)
    {
        for (int drawer = 0; drawer < size(); drawer++)
        {
            DrawerEntry entry = drawers[drawer];
            if (entry != null && entry.book().filter(book::equals).isPresent()) return true;
        }
        return false;
    }

    private void changedDrawers()
    {
        if (level instanceof ServerLevel serverLevel) check(serverLevel);
        sync();
    }

    // ---- Filling itself (CatalogAutoFill) ----

    public boolean autoFills()
    {
        return autoFill;
    }

    // The book type it fills with (a book item's id), or empty: new items
    public Optional<Identifier> autoFillBook()
    {
        return autoFillBook;
    }

    public void setAutoFill(boolean on, Optional<Identifier> book)
    {
        autoFill = on;
        autoFillBook = on ? book : Optional.empty();
        sync();
    }

    // How much of the drawer's item (or type) the library holds, as last checked; -1 if it doesn't count one
    public long stock(int drawer)
    {
        return drawer >= 0 && drawer < MAX_DRAWERS ? stock[drawer] : -1;
    }

    // ---- Checking against the library (server) ----

    public void serverTick(ServerLevel level)
    {
        if (level.getGameTime() % CHECK_TICKS == 0) check(level);
    }

    public void check(ServerLevel level)
    {
        LibraryControllerBlockEntity library = library(level, worldPosition);
        int newMissing = 0;
        long[] newStock = new long[MAX_DRAWERS];
        java.util.Arrays.fill(newStock, -1);
        for (int drawer = 0; drawer < size(); drawer++)
        {
            DrawerEntry entry = drawers[drawer];
            if (entry == null) continue;
            boolean there = false;
            if (library != null)
            {
                // An item drawer: its count (at any damage, as drawers match), which also says whether it's there
                if (entry.kind() == DrawerEntry.Kind.ITEM)
                {
                    newStock[drawer] = library.countMatching(entry.icon(), false);
                    there = newStock[drawer] > 0;
                }
                else
                {
                    there = library.has(entry);
                    // A type drawer: the library's amount of it (of its fluid, for a fluid drawer)
                    if (entry.kind() == DrawerEntry.Kind.TYPE && entry.transportType() != null)
                    {
                        newStock[drawer] = library.typeTotals(entry.transportType(), entry.filter())[0];
                    }
                }
            }
            // Out of knowledge (LibraryCosts): every drawer shows as missing
            if (library == null || !library.isFueled() || !there) newMissing |= 1 << drawer;
        }
        if (newMissing != missing || !java.util.Arrays.equals(newStock, stock))
        {
            missing = newMissing;
            System.arraycopy(newStock, 0, stock, 0, MAX_DRAWERS);
            sync();
        }
    }

    // ---- Library (LibraryMember) ----

    @Override public @Nullable BlockPos getLibrary() { return libraryLink.library(); }
    @Override public void setLibrary(@Nullable BlockPos controller) { libraryLink.setLibrary(controller); }
    @Override public boolean isLocked() { return libraryLink.locked(); }
    @Override public void setLocked(boolean locked) { libraryLink.setLocked(locked); }

    // ---- Colour (ITintHolder) ----

    @Override public int getColor(int region) { return tints.getColor(region); }
    @Override public void setColor(int region, int color) { tints.setColor(region, color); }
    // A drawer with a fixed colour (Barter: gold, trades: emerald) shows that, whatever it was dyed
    @Override
    public int getTint(int tintIndex)
    {
        DrawerEntry entry = drawer(tintIndex - 1);
        if (entry != null && entry.hasTint()) return entry.tint();
        return tints.getTint(tintIndex);
    }

    // The case colour goes with the item (dyed_color), like the other dyeable blocks; drawer settings don't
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

    // ---- Saving and syncing ----

    @Override
    protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        List<DrawerEntry.Slot> set = new ArrayList<>();
        for (int drawer = 0; drawer < MAX_DRAWERS; drawer++)
        {
            if (drawers[drawer] != null) set.add(new DrawerEntry.Slot(drawer, drawers[drawer]));
        }
        output.store(TAG_DRAWERS, DrawerEntry.Slot.CODEC.listOf(), set);
        output.putInt(TAG_MISSING, missing);
        output.putBoolean(TAG_AUTO_FILL, autoFill);
        autoFillBook.ifPresent(book -> output.store(TAG_AUTO_FILL_BOOK, Identifier.CODEC, book));
        // A list of longs (Codec.LONG.listOf()): the stock, for clients
        output.store(TAG_STOCK, com.mojang.serialization.Codec.LONG.listOf(), java.util.Arrays.stream(stock).boxed().toList());
        tints.save(output);
        libraryLink.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        int[] fixedBefore = fixedTints();
        java.util.Arrays.fill(drawers, null);
        for (DrawerEntry.Slot slot : input.read(TAG_DRAWERS, DrawerEntry.Slot.CODEC.listOf()).orElse(List.of()))
        {
            if (slot.drawer() >= 0 && slot.drawer() < MAX_DRAWERS) drawers[slot.drawer()] = slot.entry();
        }
        missing = input.getIntOr(TAG_MISSING, 0);
        autoFill = input.getBooleanOr(TAG_AUTO_FILL, false);
        autoFillBook = input.read(TAG_AUTO_FILL_BOOK, Identifier.CODEC);
        java.util.Arrays.fill(stock, -1);
        List<Long> savedStock = input.read(TAG_STOCK, com.mojang.serialization.Codec.LONG.listOf()).orElse(List.of());
        for (int drawer = 0; drawer < Math.min(MAX_DRAWERS, savedStock.size()); drawer++) stock[drawer] = savedStock.get(drawer);
        libraryLink.load(input);
        // Only re-mesh on clients when a colour changed
        // (a drawer's fixed colour changing counts too)
        boolean colours = level == null || !level.isClientSide() || !java.util.Arrays.equals(fixedBefore, fixedTints());
        for (int region = 0; region <= MAX_DRAWERS && !colours; region++)
        {
            String key = region == 0 ? "color" : "color" + region;
            if (input.getIntOr(key, CBTintBlockEntity.UNDYED) != tints.getColor(region)) colours = true;
        }
        if (colours) tints.load(input);
    }

    // Each drawer's fixed colour, or -1
    private int[] fixedTints()
    {
        int[] fixed = new int[MAX_DRAWERS];
        for (int drawer = 0; drawer < MAX_DRAWERS; drawer++) fixed[drawer] = drawers[drawer] == null ? -1 : drawers[drawer].tint();
        return fixed;
    }

}
