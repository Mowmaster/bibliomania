package com.mowmaster.bibliomania.Compat;

import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;

// Equipment slots added by other mods (Curios), for the rest of Bibliomania: which items a player wears there (an
// Atlas, Reading Glasses) and putting an item back into one (the Book of Death returning a player's things).
// This class never names another mod's classes, so it's safe to load without them. When Curios is installed,
// Compat/Curios/CuriosSlots sets the provider (Bibliomania's constructor, behind ModList.isLoaded); without it there
// are simply no extra slots.
public final class ExtraSlots
{
    private ExtraSlots() {}

    // One filled slot: the slot type ("head", "charm"...), its index within that type, the item (the live stack), and
    // whether the slot is shown (Curios' eye button on each slot; false: the player switched it to hidden). Hidden only
    // changes what's drawn (a worn Atlas's map: ClientSide/AtlasHud), never what the item does.
    public record SlotItem(String slot, int index, ItemStack stack, boolean visible) {}

    public interface Provider
    {
        // Every non-empty extra slot of this entity
        List<SlotItem> items(LivingEntity entity);

        // Puts the stack into that slot if it's empty (and still exists); false if it couldn't
        boolean put(LivingEntity entity, String slot, int index, ItemStack stack);
    }

    private static final Provider NONE = new Provider()
    {
        @Override
        public List<SlotItem> items(LivingEntity entity)
        {
            return List.of();
        }

        @Override
        public boolean put(LivingEntity entity, String slot, int index, ItemStack stack)
        {
            return false;
        }
    };

    private static Provider provider = NONE;

    public static void setProvider(Provider newProvider)
    {
        provider = newProvider;
    }

    public static List<SlotItem> items(LivingEntity entity)
    {
        return provider.items(entity);
    }

    // Just the items
    public static List<ItemStack> stacks(LivingEntity entity)
    {
        List<ItemStack> stacks = new ArrayList<>();
        for (SlotItem item : provider.items(entity)) stacks.add(item.stack());
        return stacks;
    }

    public static boolean put(LivingEntity entity, String slot, int index, ItemStack stack)
    {
        return provider.put(entity, slot, index, stack);
    }
}
