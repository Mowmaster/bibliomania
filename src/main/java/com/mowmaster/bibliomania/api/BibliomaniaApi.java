package com.mowmaster.bibliomania.api;

import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.mowlib.transport.TransportType;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.resource.Resource;
import org.jetbrains.annotations.Nullable;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

// Bibliomania for other mods: what another mod can add to Bibliomania's books and libraries, all in one place. Only
// this package (api/) and the classes it names are meant to stay as they are from one version to the next.
//
// Books of your own
// - A storage book for your own transport type (MowLib TransportType, registered in TransportTypes.REGISTRY): extend
//   StorageBookBlock and StorageBookItem in your own registers, with a block entity type of your own (extending
//   StorageBookBlockEntity if it should work on a Reading Lectern), and register what clicks on it do with
//   StorageBookBehaviours.register(typeId, behaviour) during common setup. Being one of Bibliomania's books, it goes on
//   Bookcases, on lecterns and into libraries by itself.
// - Any other book: its block extends BookBlock (so it stands on Bookcases, BookcaseBlock#isShelfBook) and its item
//   implements ShelvedBook (its storage for hoppers and pipes, its shelf tick, its reading HUD paper).
// - Card Catalog drawers: registerCatalogType (below) for storage books of your type (a drawer for the one resource in
//   the book, as Bibliomania does for fluids); CatalogBook on any other book's item.
// - The Library Controller shows a book from any mod: right-click it with the book; a new controller picks any book
//   block's item at random.
//
// Pipes and cables
// - Bookcases, the Storage Access Point (in and out, paid for) and the Player Storage Interface (in) answer every
//   transport type's block capability (TransportType#registerBlockCapability), from every side. A pipe mod needs
//   nothing from Bibliomania: ask the block for its type's capability (TransportType#getBlockHandler, or
//   Level#getCapability with the type's BlockCapability). A pipe that only joins blocks it knows (a block class or
//   interface of its own) has to also join blocks that answer its capability to reach these.
// - registerCostUnit (below): how much of your type moving costs as one unit, when costs are per unit.
//
// Library parts
// - A block entity that implements LibraryMember (keep its link in a LibraryLink, as Bibliomania's blocks do) joins a
//   library like Bibliomania's own blocks: touching the library, or linked with the Librarian's Quill, and locked by the
//   Librarian's Seal. library(level, pos) below is then its library.
//
// Register from common setup (FMLCommonSetupEvent); registering more than once replaces the earlier one.
public final class BibliomaniaApi
{
    private BibliomaniaApi() {}

    // ConcurrentHashMap: safe when several mods register at once (common setup runs mods on several threads)
    private static final Map<Identifier, CatalogType<?>> CATALOG_TYPES = new ConcurrentHashMap<>();
    private static final Map<Identifier, Integer> COST_UNITS = new ConcurrentHashMap<>();

    // ---- Card Catalogs ----

    // How Card Catalog drawers look for storage books of a transport type (by its id, TransportType#getId)
    public static void registerCatalogType(Identifier typeId, CatalogType<?> catalog)
    {
        CATALOG_TYPES.put(typeId, catalog);
    }

    // The one registered for a type, or null
    public static @Nullable CatalogType<?> catalogType(Identifier typeId)
    {
        return CATALOG_TYPES.get(typeId);
    }

    // ---- Library costs ----

    // How much of a type is one unit for library costs (when ServerConfig's cost mode is per unit): a bucket of fluid
    // (1000) and 1000 FE are Bibliomania's; anything else is 1 a unit unless registered here
    public static void registerCostUnit(Identifier typeId, int unit)
    {
        COST_UNITS.put(typeId, Math.max(1, unit));
    }

    // The registered unit, or 0 if none
    public static int costUnit(Identifier typeId)
    {
        return COST_UNITS.getOrDefault(typeId, 0);
    }

    // ---- Libraries ----

    // The library a block belongs to (a library member: a Bookcase, a lectern, a block of yours implementing
    // LibraryMember...) or whose Library Controller it is, or null (not in one, or the controller isn't loaded).
    // Server side only.
    public static @Nullable LibraryAccess library(Level level, BlockPos pos)
    {
        BlockEntity blockEntity = level.getBlockEntity(pos);
        LibraryControllerBlockEntity library = blockEntity instanceof LibraryControllerBlockEntity controller ? controller
                : blockEntity instanceof LibraryMember member ? member.library(level, pos) : null;
        return library == null ? null : new Access(library);
    }

    // A library seen through LibraryAccess: each method is what the library's own blocks use
    private record Access(LibraryControllerBlockEntity library) implements LibraryAccess
    {
        @Override
        public BlockPos controller()
        {
            return library.getBlockPos();
        }

        @Override
        public boolean isFueled()
        {
            return library.isFueled();
        }

        @Override
        public <R extends Resource> @Nullable ResourceHandler<R> storage(TransportType<R> type, BlockPos at)
        {
            return library.typeHandler(type) == null ? null : new LibraryDeposit.FullAccess<>(() -> library, type, at);
        }

        @Override
        public long[] totals(TransportType<?> type, @Nullable Resource resource)
        {
            return library.typeTotals(type, resource);
        }

        @Override
        public long count(ItemStack item, boolean exact)
        {
            return library.countMatching(item, exact);
        }

        @Override
        public ItemStack insert(ItemStack stack, BlockPos at)
        {
            return LibraryDeposit.store(library, stack, at);
        }

        @Override
        public ItemStack extract(ItemStack item, int amount, boolean exact, BlockPos at)
        {
            return library.extractMatching(item, Math.min(amount, item.getMaxStackSize()), exact, at);
        }
    }
}
