package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.storage.CBBulkItemHandler;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;

import java.util.ArrayList;
import java.util.List;

// What a Crafting Book holds (the bibliomania:crafting_contents data component):
// - slots: the 3x3 grid, row by row (slot 0 top left, 8 bottom right), each up to a stack of one item
// - selected: the slot the scroll wheel / page keys point at (where items clicked onto the book go)
// - result / craftable: what the grid crafts and how many times it can, worked out on the server whenever the
//   contents change (CraftingBookCrafting#refresh), because only the server knows the recipes. Clients just show them.
// A record compares by value, as data components must; the compact constructor pads the grid to 9 and copies it.
public record CraftingContents(int selected, List<ResourceStack<ItemResource>> slots, ResourceStack<ItemResource> result, int craftable)
{
    public static final int SIZE = 9;

    private static final ResourceStack<ItemResource> NONE = new ResourceStack<>(ItemResource.EMPTY, 0);

    public static final CraftingContents EMPTY = new CraftingContents(0, List.of(), NONE, 0);

    public static final Codec<CraftingContents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.intRange(0, SIZE - 1).optionalFieldOf("selected", 0).forGetter(CraftingContents::selected),
                    CBBulkItemHandler.STACK_CODEC.listOf().optionalFieldOf("slots", List.of()).forGetter(CraftingContents::slots),
                    CBBulkItemHandler.STACK_CODEC.optionalFieldOf("result", NONE).forGetter(CraftingContents::result),
                    Codec.INT.optionalFieldOf("craftable", 0).forGetter(CraftingContents::craftable))
            .apply(instance, CraftingContents::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, CraftingContents> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public CraftingContents
    {
        List<ResourceStack<ItemResource>> padded = new ArrayList<>(slots.subList(0, Math.min(SIZE, slots.size())));
        while (padded.size() < SIZE) padded.add(NONE);
        slots = List.copyOf(padded);
        selected = Math.floorMod(selected, SIZE);
    }

    // ---- Reading ----

    public ResourceStack<ItemResource> slot(int index)
    {
        return index >= 0 && index < SIZE ? slots.get(index) : NONE;
    }

    public int amount(int index)
    {
        return slot(index).amount();
    }

    // One of the slot's item (EMPTY if none): what the recipe sees
    public ItemStack one(int index)
    {
        ResourceStack<ItemResource> stack = slot(index);
        return stack.isEmpty() ? ItemStack.EMPTY : stack.resource().toStack(1);
    }

    public boolean isEmpty()
    {
        for (ResourceStack<ItemResource> stack : slots) if (!stack.isEmpty()) return false;
        return true;
    }

    public long total()
    {
        long total = 0;
        for (ResourceStack<ItemResource> stack : slots) total += stack.amount();
        return total;
    }

    // How full the grid is (0-1): every slot a full stack is 1. For the placed book's thickness.
    public float fullness()
    {
        float full = 0;
        for (ResourceStack<ItemResource> stack : slots)
        {
            if (!stack.isEmpty()) full += (float) stack.amount() / stack.resource().getMaxStackSize();
        }
        return full / SIZE;
    }

    // How many result items can be made: crafts x the result's count (4 crafts of 4 planks: 16)
    public long craftableItems()
    {
        return (long) craftable * result.amount();
    }

    public ItemStack resultStack()
    {
        return result.isEmpty() ? ItemStack.EMPTY : result.resource().toStack(result.amount());
    }

    // The grid as MowLib paged contents (one page per slot), for the tooltip's and reading HUD's slot grids
    public PagedContents asPages()
    {
        return new PagedContents(SIZE, selected, slots);
    }

    // ---- Changing (each returns a new CraftingContents; the result is only right again after a refresh) ----

    public CraftingContents withSelected(int newSelected)
    {
        return new CraftingContents(newSelected, slots, result, craftable);
    }

    public CraftingContents withSlot(int index, ItemResource resource, int amount)
    {
        List<ResourceStack<ItemResource>> changed = new ArrayList<>(slots);
        changed.set(index, amount > 0 && !resource.isEmpty() ? new ResourceStack<>(resource, amount) : NONE);
        return new CraftingContents(selected, changed, result, craftable);
    }

    public CraftingContents withResult(ItemStack newResult, int newCraftable)
    {
        ResourceStack<ItemResource> stack = newResult.isEmpty() ? NONE : new ResourceStack<>(ItemResource.of(newResult), newResult.getCount());
        return new CraftingContents(selected, slots, stack, newResult.isEmpty() ? 0 : newCraftable);
    }

    // How many of `resource` slot `index` can still take (0 if it holds something else)
    public int room(int index, ItemResource resource)
    {
        if (resource.isEmpty()) return 0;
        ResourceStack<ItemResource> stack = slot(index);
        if (!stack.isEmpty() && !stack.resource().equals(resource)) return 0;
        return Math.max(0, resource.getMaxStackSize() - stack.amount());
    }

    public record Inserted(CraftingContents contents, int count) {}

    public record Extracted(CraftingContents contents, ItemStack stack) {}

    // Up to `amount` of `resource` into slot `index`
    public Inserted insert(int index, ItemResource resource, int amount)
    {
        int count = Math.min(amount, room(index, resource));
        if (count <= 0) return new Inserted(this, 0);
        return new Inserted(withSlot(index, resource, amount(index) + count), count);
    }

    // Up to `max` out of slot `index`
    public Extracted extract(int index, int max)
    {
        ResourceStack<ItemResource> stack = slot(index);
        int count = Math.min(max, stack.amount());
        if (stack.isEmpty() || count <= 0) return new Extracted(this, ItemStack.EMPTY);
        return new Extracted(withSlot(index, stack.resource(), stack.amount() - count), stack.resource().toStack(count));
    }
}
