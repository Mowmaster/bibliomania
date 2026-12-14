package com.mowmaster.bibliomania.Blocks.Library;

import com.mowmaster.bibliomania.BibliomaniaTags;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChiseledBookShelfBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;
import org.jetbrains.annotations.Nullable;

// Storage containers in a library: chests, barrels, shulker boxes, and any block in #bibliomania:library_containers
// that has an item handler (NeoForge's Capabilities.Item.BLOCK). The walk takes them in like Chiseled Bookshelves
// (touching a member, or linked with the Quill); their slots are library storage after the books of the same
// priority (default 0; the Priority Scroll sets it, kept in the block entity's persistent data like a chiseled shelf's).
// What goes in or out of one costs containerCostMultiplier times as much (server config, default 4): Counted counts it.
public final class LibraryContainers
{
    private LibraryContainers() {}

    public static boolean isContainer(Level level, BlockPos pos, @Nullable BlockEntity blockEntity)
    {
        if (blockEntity == null || blockEntity instanceof LibraryMember || blockEntity instanceof ChiseledBookShelfBlockEntity) return false;
        if (!blockEntity.getBlockState().is(BibliomaniaTags.LIBRARY_CONTAINERS)) return false;
        return level.getCapability(Capabilities.Item.BLOCK, pos, null) != null;
    }

    // The container's item handler, or null. A double chest's two halves give the same (combined) handler, so only
    // the left half counts: the right half gives null.
    public static @Nullable ResourceHandler<ItemResource> handler(Level level, BlockPos pos)
    {
        BlockState state = level.getBlockState(pos);
        if (state.hasProperty(BlockStateProperties.CHEST_TYPE) && state.getValue(BlockStateProperties.CHEST_TYPE) == ChestType.RIGHT) return null;
        return level.getCapability(Capabilities.Item.BLOCK, pos, null);
    }

    // A container's handler that tells the library how much moved through it (for the cost multiplier). Implements
    // NeoForge's ResourceHandler directly: every call goes to the container's own handler.
    public static final class Counted implements ResourceHandler<ItemResource>
    {
        private final ResourceHandler<ItemResource> handler;
        private final LibraryControllerBlockEntity library;

        public Counted(ResourceHandler<ItemResource> handler, LibraryControllerBlockEntity library)
        {
            this.handler = handler;
            this.library = library;
        }

        @Override public int size() { return handler.size(); }
        @Override public ItemResource getResource(int index) { return handler.getResource(index); }
        @Override public long getAmountAsLong(int index) { return handler.getAmountAsLong(index); }
        @Override public long getCapacityAsLong(int index, ItemResource resource) { return handler.getCapacityAsLong(index, resource); }
        @Override public boolean isValid(int index, ItemResource resource) { return handler.isValid(index, resource); }

        @Override
        public int insert(int index, ItemResource resource, int amount, TransactionContext transaction)
        {
            int moved = handler.insert(index, resource, amount, transaction);
            library.countContainerMove(moved, transaction);
            return moved;
        }

        @Override
        public int extract(int index, ItemResource resource, int amount, TransactionContext transaction)
        {
            int moved = handler.extract(index, resource, amount, transaction);
            library.countContainerMove(moved, transaction);
            return moved;
        }
    }
}
