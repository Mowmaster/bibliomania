package com.mowmaster.bibliomania.api;

import com.mowmaster.mowlib.transport.TransportType;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.resource.Resource;
import org.jetbrains.annotations.Nullable;

// A library, as another mod's blocks see it (BibliomaniaApi#library). Everything that moves things in or out is paid
// for as the library's own blocks are (its knowledge, LibraryCosts: the cost grows with the distance from `at`, the
// block doing it, to the controller); when the library can't pay, nothing moves. Server side only; ask again each
// time (a library changes as blocks join and leave), don't keep one.
public interface LibraryAccess
{
    // Where its Library Controller is
    BlockPos controller();

    // Whether it can pay for moves now (it has knowledge, or the fuel to make some, or costs are off)
    boolean isFueled();

    // The library's storage of one transport type, in and out, exactly as a Storage Access Point gives it to pipes
    // (every book of that type in the library as one; paid for from `at`), or null if it has none of that type
    <R extends Resource> @Nullable ResourceHandler<R> storage(TransportType<R> type, BlockPos at);

    // How much of a type the library holds, and has room for: {amount, capacity}. With a resource, only that one
    // (as a Card Catalog drawer for a fluid counts).
    long[] totals(TransportType<?> type, @Nullable Resource resource);

    // How many of an item the library holds. Exact: the same item with the same components; not exact ("item-like"):
    // tools and the like at any wear or enchantments, other items at any damage.
    long count(ItemStack item, boolean exact);

    // Stores the stack in the library (paid for from `at`); returns what didn't go in
    ItemStack insert(ItemStack stack, BlockPos at);

    // Takes up to `amount` (one stack at most) of an item out (paid for from `at`); EMPTY if there's none or it
    // can't pay. Item-like: the real stack it found (a worn tool comes out worn).
    ItemStack extract(ItemStack item, int amount, boolean exact, BlockPos at);
}
