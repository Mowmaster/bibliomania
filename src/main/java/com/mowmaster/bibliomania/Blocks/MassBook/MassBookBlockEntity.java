package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Book.PickupableBook;
import com.mowmaster.bibliomania.Blocks.Library.LibraryPriority;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import com.mowmaster.mowlib.display.ISpinningItemHolder;
import com.mowmaster.mowlib.filter.HeldFilters;
import com.mowmaster.mowlib.filter.IFilterHolder;
import com.mowmaster.mowlib.paging.IPageHolder;
import com.mowmaster.mowlib.registry.MowLibDataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;

// A placed Mass Book: its MassContents, filter and library priority. The selected variant spins above it (MowLib's
// SpinningItemRenderer); the page keys and the corner arrows step through the variants (MowLib IPageHolder).
public class MassBookBlockEntity extends CBSyncedBlockEntity implements PickupableBook, IPageHolder, ISpinningItemHolder, LibraryPriority.Holder, IFilterHolder
{
    private static final String TAG_CONTENTS = "mass";
    private static final String TAG_PRIORITY = "priority";
    private static final String TAG_FILTER = "filter";

    private MassContents contents = MassContents.EMPTY;
    private boolean pickedUp;
    private int priority;
    private ItemStack filter = ItemStack.EMPTY;

    public MassBookBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.MASS_BOOK.get(), pos, state);
    }

    public MassContents contents()
    {
        return contents;
    }

    public int capacity()
    {
        int base = getBlockState().getBlock() instanceof MassBookBlock book ? book.baseCapacity() : 0;
        return MassContents.capacity(base, contents.tier());
    }

    // ---- In and out (server) ----

    // As much of the stack as fits (its own kind only, and what the filter allows). Returns how many went in.
    public int insert(ItemStack stack)
    {
        ItemResource resource = ItemResource.of(stack);
        if (!MassBookBlock.storable(resource) || !HeldFilters.allows(filter, resource)) return 0;
        MassContents.Inserted result = contents.insert(resource, stack.getCount(), capacity());
        if (result.count() > 0) setContents(result.contents());
        return result.count();
    }

    // Up to `max` of the selected variant (no more than a stack)
    public ItemStack extractSelected(int max)
    {
        MassContents.Extracted result = contents.extract(contents.selectedIndex(), max);
        if (!result.stack().isEmpty()) setContents(result.contents());
        return result.stack();
    }

    private void setContents(MassContents changed)
    {
        contents = changed;
        setChanged();
        if (level == null) return;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (getBlockState().getBlock() instanceof BookBlock book) book.updateThickness(level, worldPosition, getBlockState(), contents.fullness(capacity()));
    }

    // ---- Pages: the variants (IPageHolder) ----

    @Override public int getPageCount() { return Math.max(1, contents.filled().size()); }
    @Override public int getPage() { return contents.selected(); }

    @Override
    public void setPage(int page)
    {
        if (!contents.isEmpty()) setContents(contents.withSelected(page));
    }

    // ---- The selected variant spinning above (ISpinningItemHolder) ----

    @Override public ItemStack getDisplayedItem() { return contents.shown(); }
    @Override public double getDisplayHeight() { return (getBlockState().getValue(BookBlock.THICKNESS) + 4) / 16.0; }
    @Override public float getDisplayScale() { return 1.5f; }

    // ---- Filter (IFilterHolder, MowLib HeldFilters) ----

    @Override
    public ItemStack getFilter()
    {
        return filter;
    }

    @Override
    public boolean insertFilter(ItemStack stack)
    {
        if (!filter.isEmpty() || !HeldFilters.isFilter(stack)) return false;
        filter = stack.split(1);
        filterChanged();
        return true;
    }

    @Override
    public ItemStack removeFilter()
    {
        ItemStack removed = filter;
        filter = ItemStack.EMPTY;
        if (!removed.isEmpty()) filterChanged();
        return removed;
    }

    private void filterChanged()
    {
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- Library priority (LibraryPriority) ----

    @Override public int getPriority() { return priority; }
    @Override public int maxPriority() { return LibraryPriority.MAX_BOOK; }

    @Override
    public void setPriority(int newPriority)
    {
        if (newPriority == priority) return;
        priority = newPriority;
        setChanged();
        if (level != null) level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
    }

    // ---- Block <-> item (PickupableBook) ----

    @Override
    public ItemStack toItem()
    {
        ItemStack stack = new ItemStack(getBlockState().getBlock());
        stack.applyComponents(collectComponents());
        return stack;
    }

    @Override
    public void markPickedUp()
    {
        pickedUp = true;
    }

    @Override
    protected void applyImplicitComponents(DataComponentGetter components)
    {
        super.applyImplicitComponents(components);
        MassContents saved = components.get(DataComponentRegistry.MASS_CONTENTS.get());
        contents = saved == null ? MassContents.EMPTY : saved;
        Integer itemPriority = components.get(DataComponentRegistry.PRIORITY.get());
        priority = itemPriority == null ? 0 : itemPriority;
        ItemStackTemplate itemFilter = components.get(MowLibDataComponents.HELD_FILTER.get());
        filter = itemFilter == null ? ItemStack.EMPTY : itemFilter.create();
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components)
    {
        super.collectImplicitComponents(components);
        components.set(DataComponentRegistry.MASS_CONTENTS.get(), contents);
        if (priority > 0) components.set(DataComponentRegistry.PRIORITY.get(), priority);
        if (!filter.isEmpty()) components.set(MowLibDataComponents.HELD_FILTER.get(), ItemStackTemplate.fromNonEmptyStack(filter));
    }

    // Removed by anything other than a pickup: drop the book with its contents
    @Override
    public void preRemoveSideEffects(BlockPos pos, BlockState state)
    {
        if (pickedUp || !(level instanceof ServerLevel)) return;
        Containers.dropItemStack(level, pos.getX(), pos.getY(), pos.getZ(), toItem());
    }

    // ---- Saving and syncing ----

    @Override
    protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        output.store(TAG_CONTENTS, MassContents.CODEC, contents);
        output.putInt(TAG_PRIORITY, priority);
        if (!filter.isEmpty()) output.store(TAG_FILTER, ItemStack.OPTIONAL_CODEC, filter);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        contents = input.read(TAG_CONTENTS, MassContents.CODEC).orElse(MassContents.EMPTY);
        priority = input.getIntOr(TAG_PRIORITY, 0);
        filter = input.read(TAG_FILTER, ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
    }
}
