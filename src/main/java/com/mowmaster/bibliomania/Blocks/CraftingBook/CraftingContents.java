package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.storage.CBBulkItemHandler;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;

// What a Crafting Book holds (the bibliomania:crafting_contents data component):
// - slots: the 3x3 grid, row by row (slot 0 top left, 8 bottom right), each up to a stack of one item
// - tags: slots that stand for an item tag instead (set with MowLib's Tag Getter): they hold no items themselves. The
//   recipe sees the tag's first item; crafting in a library uses whichever item of the tag the library has most of
//   (CraftingBookCrafting). Kept sparse: (slot, tag id) pairs.
// - selected: the slot the scroll wheel / page keys point at (where items clicked onto the book go)
// - result / craftable: what the grid crafts and how many times it can, worked out on the server whenever the
//   contents change (CraftingBookCrafting#refresh), because only the server knows the recipes. Clients just show them.
// - recipe / recipes: when more than one recipe matches the grid, the one picked (its id; none: vanilla's own pick),
//   and how many match (2 and up: the placed book shows a gold result slot and arrows to pick another)
// A record compares by value, as data components must; the compact constructor pads the grid to 9, copies it, and
// keeps the tags in slot order (one per slot; a tag slot's items are dropped).
public record CraftingContents(int selected, List<ResourceStack<ItemResource>> slots, ResourceStack<ItemResource> result, int craftable,
                               List<TagSlot> tags, Optional<Identifier> recipe, int recipes)
{
    public static final int SIZE = 9;

    private static final ResourceStack<ItemResource> NONE = new ResourceStack<>(ItemResource.EMPTY, 0);

    public static final CraftingContents EMPTY = new CraftingContents(0, List.of(), NONE, 0, List.of(), Optional.empty(), 0);

    // One tag slot: which slot, and the item tag's id
    public record TagSlot(int slot, Identifier tag)
    {
        public static final Codec<TagSlot> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        Codec.intRange(0, SIZE - 1).fieldOf("slot").forGetter(TagSlot::slot),
                        Identifier.CODEC.fieldOf("tag").forGetter(TagSlot::tag))
                .apply(instance, TagSlot::new));
    }

    // Books from before tags and recipe picks load with none (the optional fields' defaults)
    public static final Codec<CraftingContents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.intRange(0, SIZE - 1).optionalFieldOf("selected", 0).forGetter(CraftingContents::selected),
                    CBBulkItemHandler.STACK_CODEC.listOf().optionalFieldOf("slots", List.of()).forGetter(CraftingContents::slots),
                    CBBulkItemHandler.STACK_CODEC.optionalFieldOf("result", NONE).forGetter(CraftingContents::result),
                    Codec.INT.optionalFieldOf("craftable", 0).forGetter(CraftingContents::craftable),
                    TagSlot.CODEC.listOf().optionalFieldOf("tags", List.of()).forGetter(CraftingContents::tags),
                    Identifier.CODEC.optionalFieldOf("recipe").forGetter(CraftingContents::recipe),
                    Codec.INT.optionalFieldOf("recipes", 0).forGetter(CraftingContents::recipes))
            .apply(instance, CraftingContents::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, CraftingContents> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public CraftingContents
    {
        List<ResourceStack<ItemResource>> padded = new ArrayList<>(slots.subList(0, Math.min(SIZE, slots.size())));
        while (padded.size() < SIZE) padded.add(NONE);
        // One tag per slot (the first given wins), in slot order; a tag slot holds no items
        List<TagSlot> sorted = new ArrayList<>();
        for (TagSlot tag : tags)
        {
            if (tag.slot() < 0 || tag.slot() >= SIZE || sorted.stream().anyMatch(each -> each.slot() == tag.slot())) continue;
            sorted.add(tag);
            padded.set(tag.slot(), NONE);
        }
        sorted.sort(Comparator.comparingInt(TagSlot::slot));
        slots = List.copyOf(padded);
        tags = List.copyOf(sorted);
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

    // The item tag a slot stands for, if it's a tag slot
    public Optional<Identifier> tag(int index)
    {
        for (TagSlot tag : tags) if (tag.slot() == index) return Optional.of(tag.tag());
        return Optional.empty();
    }

    public boolean isTag(int index)
    {
        return tag(index).isPresent();
    }

    // One of the slot's item (EMPTY if none): what the recipe sees. A tag slot: the tag's first item.
    public ItemStack one(int index)
    {
        Optional<Identifier> tag = tag(index);
        if (tag.isPresent()) return firstOf(tag.get());
        ResourceStack<ItemResource> stack = slot(index);
        return stack.isEmpty() ? ItemStack.EMPTY : stack.resource().toStack(1);
    }

    // The item tag with this id
    public static TagKey<Item> tagKey(Identifier tag)
    {
        return TagKey.create(Registries.ITEM, tag);
    }

    // The tag's first item (what a tag slot is shown and matched as), or EMPTY if the tag has none. Item tags are
    // synced to clients, so this works on both sides.
    public static ItemStack firstOf(Identifier tag)
    {
        Iterator<Holder<Item>> items = BuiltInRegistries.ITEM.getTagOrEmpty(tagKey(tag)).iterator();
        return items.hasNext() ? new ItemStack(items.next()) : ItemStack.EMPTY;
    }

    public boolean isEmpty()
    {
        if (!tags.isEmpty()) return false;
        for (ResourceStack<ItemResource> stack : slots) if (!stack.isEmpty()) return false;
        return true;
    }

    public long total()
    {
        long total = 0;
        for (ResourceStack<ItemResource> stack : slots) total += stack.amount();
        return total;
    }

    // How full the grid is (0-1): every slot a full stack is 1. For the placed book's thickness. (Tag slots hold none.)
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

    // Whether more than one recipe matches the grid (the placed book offers to pick another)
    public boolean hasRecipeChoice()
    {
        return recipes > 1;
    }

    // The grid as MowLib paged contents (one page per slot), for the tooltip's and reading HUD's slot grids. A tag slot
    // shows as one of its tag's first item.
    public PagedContents asPages()
    {
        List<ResourceStack<ItemResource>> shown = new ArrayList<>(slots);
        for (TagSlot tag : tags)
        {
            ItemStack first = firstOf(tag.tag());
            if (!first.isEmpty()) shown.set(tag.slot(), new ResourceStack<>(ItemResource.of(first), 1));
        }
        return new PagedContents(SIZE, selected, shown);
    }

    // ---- Changing (each returns a new CraftingContents; the result is only right again after a refresh) ----

    public CraftingContents withSelected(int newSelected)
    {
        return new CraftingContents(newSelected, slots, result, craftable, tags, recipe, recipes);
    }

    // Items in a slot (a tag slot stops being one)
    public CraftingContents withSlot(int index, ItemResource resource, int amount)
    {
        List<ResourceStack<ItemResource>> changed = new ArrayList<>(slots);
        changed.set(index, amount > 0 && !resource.isEmpty() ? new ResourceStack<>(resource, amount) : NONE);
        return new CraftingContents(selected, changed, result, craftable, withoutTag(index), recipe, recipes);
    }

    // A slot standing for an item tag (null: back to an empty slot). The slot's items must have been taken out first.
    public CraftingContents withTag(int index, @Nullable Identifier tag)
    {
        List<TagSlot> changed = withoutTag(index);
        if (tag != null) changed.add(new TagSlot(index, tag));
        return new CraftingContents(selected, slots, result, craftable, changed, recipe, recipes);
    }

    private List<TagSlot> withoutTag(int index)
    {
        List<TagSlot> changed = new ArrayList<>(tags);
        changed.removeIf(each -> each.slot() == index);
        return changed;
    }

    // The recipe picked among several that match (empty: vanilla's own pick)
    public CraftingContents withRecipe(Optional<Identifier> newRecipe)
    {
        return new CraftingContents(selected, slots, result, craftable, tags, newRecipe, recipes);
    }

    // What the grid makes, how many times, and how many recipes match it (CraftingBookCrafting#refresh)
    public CraftingContents withResult(ItemStack newResult, int newCraftable, int matching)
    {
        ResourceStack<ItemResource> stack = newResult.isEmpty() ? NONE : new ResourceStack<>(ItemResource.of(newResult), newResult.getCount());
        return new CraftingContents(selected, slots, stack, newResult.isEmpty() ? 0 : newCraftable, tags, recipe, newResult.isEmpty() ? 0 : matching);
    }

    // How many of `resource` slot `index` can still take (0 if it holds something else, or stands for a tag)
    public int room(int index, ItemResource resource)
    {
        if (resource.isEmpty() || isTag(index)) return 0;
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
