package com.mowmaster.bibliomania.Compat.Curios;

import net.minecraft.core.NonNullList;
import com.mowmaster.bibliomania.Compat.ExtraSlots;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import top.theillusivec4.curios.api.CuriosApi;
import top.theillusivec4.curios.api.type.capability.ICuriosItemHandler;
import top.theillusivec4.curios.api.type.inventory.ICurioStacksHandler;
import top.theillusivec4.curios.api.type.inventory.IDynamicStackHandler;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;

// Curios' slots for ExtraSlots. Only loaded when Curios is installed: Bibliomania's constructor calls install() behind
// ModList.get().isLoaded("curios"), and nothing else names this class. (Java loads a class the first time it's used,
// so with Curios missing, this file and the Curios classes it names are never touched.)
// Built against Curios' API jar (compileOnly in build.gradle): 17.x on 26.3, 15.x on 26.1.2, the same calls in both.
// Which slots a player has, and which items go in them, is data: data/bibliomania/curios/entities/bibliomania.json
// asks Curios for a head and a charm slot on players; data/curios/tags/item/head.json and charm.json list our items.
// Cosmetic slots are skipped: what's worn there is only for looks.
public final class CuriosSlots implements ExtraSlots.Provider
{
    private CuriosSlots() {}

    public static void install()
    {
        ExtraSlots.setProvider(new CuriosSlots());
    }

    @Override
    public List<ExtraSlots.SlotItem> items(LivingEntity entity)
    {
        // getCuriosInventory: the entity's curio slots (empty for entities Curios gives none)
        Optional<ICuriosItemHandler> inventory = CuriosApi.getCuriosInventory(entity);
        if (inventory.isEmpty()) return List.of();
        List<ExtraSlots.SlotItem> items = new ArrayList<>();
        // getCurios: slot type id -> that type's slots
        for (Map.Entry<String, ICurioStacksHandler> type : inventory.get().getCurios().entrySet())
        {
            IDynamicStackHandler stacks = type.getValue().getStacks();
            // getRenders: each slot's eye toggle (true: shown). Curios sends its changes to the player's own client too.
            NonNullList<Boolean> renders = type.getValue().getRenders();
            for (int i = 0; i < stacks.getSlots(); i++)
            {
                ItemStack stack = stacks.getStackInSlot(i);
                boolean visible = i >= renders.size() || renders.get(i);
                if (!stack.isEmpty()) items.add(new ExtraSlots.SlotItem(type.getKey(), i, stack, visible));
            }
        }
        return items;
    }

    @Override
    public boolean put(LivingEntity entity, String slot, int index, ItemStack stack)
    {
        Optional<ICuriosItemHandler> inventory = CuriosApi.getCuriosInventory(entity);
        if (inventory.isEmpty()) return false;
        Optional<ICurioStacksHandler> type = inventory.get().getStacksHandler(slot);
        if (type.isEmpty()) return false;
        IDynamicStackHandler stacks = type.get().getStacks();
        if (index >= stacks.getSlots() || !stacks.getStackInSlot(index).isEmpty()) return false;
        stacks.setStackInSlot(index, stack);
        return true;
    }
}
