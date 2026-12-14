package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mowmaster.mowlib.storage.CBBulkItemHandler;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// What a Mass Book holds (the bibliomania:mass_contents data component): one kind of item, in any number of variants
// (the same item with different components: damage, enchantments, potion...), all sharing the book's capacity.
// - tier: the metal the storage book it was made from had (0 none, 1 copper ... 6 nether star): capacity x1 to x4
// - selected: which variant the book shows and gives out (counted among the variants that hold something)
// - stacks: the variants. An emptied variant stays as an empty entry until the ones after it go too, so each variant
//   keeps its index (the Bookcase handler, MassShelfHandler, uses them as its slots).
// A record compares by value, as data components must; the compact constructor copies the list so it can't change.
public record MassContents(int tier, int selected, List<ResourceStack<ItemResource>> stacks)
{
    public static final int MAX_TIER = 6;
    // How many different variants one book keeps (also its number of slots on a Bookcase)
    public static final int MAX_VARIANTS = 256;

    public static final MassContents EMPTY = new MassContents(0, 0, List.of());

    // Recipes can set just the tier: {"bibliomania:mass_contents": {"tier": 3}}
    public static final Codec<MassContents> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                    Codec.intRange(0, MAX_TIER).optionalFieldOf("tier", 0).forGetter(MassContents::tier),
                    Codec.INT.optionalFieldOf("selected", 0).forGetter(MassContents::selected),
                    CBBulkItemHandler.STACK_CODEC.listOf().optionalFieldOf("stacks", List.of()).forGetter(MassContents::stacks))
            .apply(instance, MassContents::new));

    public static final StreamCodec<RegistryFriendlyByteBuf, MassContents> STREAM_CODEC = ByteBufCodecs.fromCodecWithRegistries(CODEC);

    public MassContents
    {
        stacks = List.copyOf(stacks);
    }

    // ---- Capacity: the book's base amount x (1 + tier / 2) ----

    public static int capacity(int base, int tier)
    {
        return base * (2 + tier) / 2;
    }

    // "x2.5" for tier 3
    public static String multiplierText(int tier)
    {
        return tier % 2 == 0 ? "x" + (1 + tier / 2) : "x" + (1 + tier / 2) + ".5";
    }

    // The tier of a storage book with this many pages (8, 12, 16, 24, 32, 48, 64: the recipe metals in order);
    // other counts get the highest tier they reach
    public static int tierForPages(int pages)
    {
        int[] steps = {8, 12, 16, 24, 32, 48, 64};
        int tier = 0;
        for (int i = 0; i < steps.length; i++) if (pages >= steps[i]) tier = i;
        return tier;
    }

    // ---- Reading ----

    public ResourceStack<ItemResource> stack(int index)
    {
        if (index >= 0 && index < stacks.size()) return stacks.get(index);
        return new ResourceStack<>(ItemResource.EMPTY, 0);
    }

    public int amount(int index)
    {
        return stack(index).amount();
    }

    // The kind of item this book holds, or null while it's empty (it then takes any item)
    public @Nullable Item item()
    {
        for (ResourceStack<ItemResource> stack : stacks) if (!stack.isEmpty()) return stack.resource().getItem();
        return null;
    }

    public boolean isEmpty()
    {
        return item() == null;
    }

    public long total()
    {
        long total = 0;
        for (ResourceStack<ItemResource> stack : stacks) total += stack.amount();
        return total;
    }

    public float fullness(int capacity)
    {
        return capacity <= 0 ? 0f : (float) total() / capacity;
    }

    // Where this exact variant is, or -1
    public int indexOf(ItemResource resource)
    {
        for (int index = 0; index < stacks.size(); index++)
        {
            ResourceStack<ItemResource> stack = stacks.get(index);
            if (!stack.isEmpty() && stack.resource().equals(resource)) return index;
        }
        return -1;
    }

    // The indexes of the variants that hold something, in order
    public List<Integer> filled()
    {
        List<Integer> filled = new ArrayList<>();
        for (int index = 0; index < stacks.size(); index++) if (!stacks.get(index).isEmpty()) filled.add(index);
        return filled;
    }

    // The selected variant's index, or -1 when empty
    public int selectedIndex()
    {
        List<Integer> filled = filled();
        return filled.isEmpty() ? -1 : filled.get(Math.floorMod(selected, filled.size()));
    }

    // One of the selected variant (for showing), or EMPTY
    public ItemStack shown()
    {
        int index = selectedIndex();
        return index < 0 ? ItemStack.EMPTY : stack(index).resource().toStack(1);
    }

    // Whether the book can take this item at all: an empty book any item, otherwise only its own kind
    public boolean sameKind(ItemResource resource)
    {
        Item item = item();
        return !resource.isEmpty() && (item == null || resource.getItem() == item);
    }

    // ---- Changing (each returns a new MassContents) ----

    public MassContents withSelected(int newSelected)
    {
        int count = filled().size();
        return new MassContents(tier, count == 0 ? 0 : Math.floorMod(newSelected, count), stacks);
    }

    public MassContents withTier(int newTier)
    {
        return new MassContents(Math.clamp(newTier, 0, MAX_TIER), selected, stacks);
    }

    // Index `index` holding `amount` of `resource` (0: emptied). Empty entries at the end are dropped.
    public MassContents with(int index, ItemResource resource, int amount)
    {
        List<ResourceStack<ItemResource>> changed = new ArrayList<>(stacks);
        while (changed.size() <= index) changed.add(new ResourceStack<>(ItemResource.EMPTY, 0));
        changed.set(index, amount > 0 ? new ResourceStack<>(resource, amount) : new ResourceStack<>(ItemResource.EMPTY, 0));
        while (!changed.isEmpty() && changed.getLast().isEmpty()) changed.removeLast();
        MassContents result = new MassContents(tier, selected, changed);
        // Keep the selection in range (and on the same variant when one before it empties: close enough otherwise)
        return result.withSelected(selected);
    }

    // The first index a new variant can use, or -1 when the book already has MAX_VARIANTS
    public int freeIndex()
    {
        for (int index = 0; index < MAX_VARIANTS; index++) if (stack(index).isEmpty()) return index;
        return -1;
    }

    // ---- In and out ----

    public record Inserted(MassContents contents, int count) {}

    public record Extracted(MassContents contents, ItemStack stack) {}

    // As much of `amount` x `resource` as fits under `capacity`
    public Inserted insert(ItemResource resource, int amount, int capacity)
    {
        if (amount <= 0 || !sameKind(resource)) return new Inserted(this, 0);
        long room = capacity - total();
        int count = (int) Math.min(room, amount);
        if (count <= 0) return new Inserted(this, 0);
        int index = indexOf(resource);
        if (index < 0) index = freeIndex();
        if (index < 0) return new Inserted(this, 0);
        return new Inserted(with(index, resource, amount(index) + count), count);
    }

    // Up to `max` of the variant at `index`, no more than one stack of it
    public Extracted extract(int index, int max)
    {
        ResourceStack<ItemResource> stack = stack(index);
        if (stack.isEmpty() || max <= 0) return new Extracted(this, ItemStack.EMPTY);
        int count = Math.min(Math.min(max, stack.amount()), stack.resource().getMaxStackSize());
        return new Extracted(with(index, stack.resource(), stack.amount() - count), stack.resource().toStack(count));
    }
}
