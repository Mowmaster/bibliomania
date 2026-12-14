package com.mowmaster.bibliomania.Blocks.Requestor;

import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.CrafterBlockEntity;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// How a Patterned Storage Requestor fills a vanilla Crafter in front of it, so the recipe laid out in the crafter is
// kept: items are spread one at a time over the slots that already hold the same item (round the slots, up to a full
// stack each); items that don't stack (and items with no slot of their own yet) each take an empty slot. The pattern's
// order is kept, and disabled slots are never used. All or nothing: plan works on copies, and only a plan where
// everything fits is written into the crafter.
public final class CrafterFill
{
    private CrafterFill() {}

    // The crafter's slots after adding `stacks` (in pattern order), or null if they don't all fit
    public static @Nullable List<ItemStack> plan(CrafterBlockEntity crafter, List<ItemStack> stacks)
    {
        int size = crafter.getContainerSize();
        List<ItemStack> slots = new ArrayList<>();
        for (int slot = 0; slot < size; slot++) slots.add(crafter.getItem(slot).copy());
        for (ItemStack original : stacks)
        {
            ItemStack stack = original.copy();
            if (stack.getMaxStackSize() <= 1)
            {
                // Unstackable: one empty slot per item
                while (!stack.isEmpty())
                {
                    int empty = firstEmpty(crafter, slots);
                    if (empty < 0) return null;
                    slots.set(empty, stack.split(1));
                }
                continue;
            }
            List<Integer> matching = matching(crafter, slots, stack);
            if (matching.isEmpty())
            {
                int empty = firstEmpty(crafter, slots);
                if (empty < 0) return null;
                slots.set(empty, stack.split(1));
                matching = List.of(empty);
            }
            // One at a time round the matching slots, so they end up as even as they can
            while (!stack.isEmpty())
            {
                boolean placed = false;
                for (int slot : matching)
                {
                    if (stack.isEmpty()) break;
                    ItemStack there = slots.get(slot);
                    if (there.getCount() >= there.getMaxStackSize()) continue;
                    there.grow(1);
                    stack.shrink(1);
                    placed = true;
                }
                if (!placed) return null;
            }
        }
        return slots;
    }

    public static void apply(CrafterBlockEntity crafter, List<ItemStack> slots)
    {
        for (int slot = 0; slot < slots.size(); slot++) crafter.setItem(slot, slots.get(slot));
        crafter.setChanged();
    }

    private static int firstEmpty(CrafterBlockEntity crafter, List<ItemStack> slots)
    {
        for (int slot = 0; slot < slots.size(); slot++) if (slots.get(slot).isEmpty() && !crafter.isSlotDisabled(slot)) return slot;
        return -1;
    }

    private static List<Integer> matching(CrafterBlockEntity crafter, List<ItemStack> slots, ItemStack stack)
    {
        List<Integer> found = new ArrayList<>();
        for (int slot = 0; slot < slots.size(); slot++)
        {
            if (!crafter.isSlotDisabled(slot) && ItemStack.isSameItemSameComponents(slots.get(slot), stack)) found.add(slot);
        }
        return found;
    }
}
