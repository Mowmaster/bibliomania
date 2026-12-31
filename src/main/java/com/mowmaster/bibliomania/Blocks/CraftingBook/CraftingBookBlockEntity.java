package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Book.PickupableBook;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import com.mowmaster.mowlib.paging.IPageHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponentGetter;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;

// A placed Crafting Book: its CraftingContents (the 3x3 grid, the selected slot, what it makes). CraftingBookRenderer
// draws the grid on the left page and the result on the right; the page keys and corner arrows move the selected slot.
public class CraftingBookBlockEntity extends CBSyncedBlockEntity implements PickupableBook, IPageHolder
{
    private static final String TAG_CONTENTS = "crafting";

    private CraftingContents contents = CraftingContents.EMPTY;
    private boolean pickedUp;

    public CraftingBookBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.CRAFTING_BOOK.get(), pos, state);
    }

    public CraftingContents contents()
    {
        return contents;
    }

    // Saves, works out the result again (server), syncs and sets the thickness
    public void setContents(CraftingContents changed)
    {
        contents = level instanceof ServerLevel serverLevel ? CraftingBookCrafting.refresh(serverLevel, changed) : changed;
        setChanged();
        if (level == null) return;
        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
        if (getBlockState().getBlock() instanceof BookBlock book) book.updateThickness(level, worldPosition, getBlockState(), contents.fullness());
    }

    // As much of the stack as fits into slot `slot`; returns how many went in
    public int insert(int slot, ItemStack stack)
    {
        return insert(slot, stack, stack.getCount());
    }

    // Puts up to `max` of the stack into the slot; returns how many went in
    public int insert(int slot, ItemStack stack, int max)
    {
        CraftingContents.Inserted result = contents.insert(slot, ItemResource.of(stack), Math.min(max, stack.getCount()));
        if (result.count() > 0) setContents(result.contents());
        return result.count();
    }

    public ItemStack extract(int slot, int max)
    {
        CraftingContents.Extracted result = contents.extract(slot, max);
        if (!result.stack().isEmpty()) setContents(result.contents());
        return result.stack();
    }

    // ---- Pages: the selected slot (IPageHolder) ----

    @Override public int getPageCount() { return CraftingContents.SIZE; }
    @Override public int getPage() { return contents.selected(); }

    @Override
    public void setPage(int page)
    {
        contents = contents.withSelected(page);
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
        CraftingContents saved = components.get(DataComponentRegistry.CRAFTING_CONTENTS.get());
        contents = saved == null ? CraftingContents.EMPTY : saved;
    }

    @Override
    protected void collectImplicitComponents(DataComponentMap.Builder components)
    {
        super.collectImplicitComponents(components);
        if (!contents.isEmpty()) components.set(DataComponentRegistry.CRAFTING_CONTENTS.get(), contents);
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
        if (!contents.isEmpty()) output.store(TAG_CONTENTS, CraftingContents.CODEC, contents);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        contents = input.read(TAG_CONTENTS, CraftingContents.CODEC).orElse(CraftingContents.EMPTY);
    }
}
