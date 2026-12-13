package com.mowmaster.bibliomania.Blocks.Book;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.mowmaster.bibliomania.Compat.ExtraSlots;
import com.mowmaster.mowlib.storage.StorageInteractions;
import net.minecraft.core.UUIDUtil;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// A Book of Death placed by the free grave (ServerConfig [death_book] freeGrave): whose it is, its own id (the Death
// Compass and the respawn hand-out find it by this), and where each item was when the player died, so picking the
// book up puts everything back in the same slots (inventory, armour, offhand, Curios slots).
// Kept in the BookBlockEntity ("grave"), which is synced, so the owner's client can draw the beam (GraveBeams).
public record Grave(UUID owner, UUID id, List<Slotted> layout)
{
    // One item and where it was: slot INVENTORY is the player's inventory (index as in Inventory#getItem: 0-35 the
    // main inventory and hotbar, then armour and the offhand), anything else an extra slot type (Curios: "head"...)
    public record Slotted(String slot, int index, ItemStack stack)
    {
        public static final String INVENTORY = "";

        // RecordCodecBuilder: a codec for a record, one field at a time (name, codec, getter)
        public static final Codec<Slotted> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                Codec.STRING.fieldOf("slot").forGetter(Slotted::slot),
                Codec.INT.fieldOf("index").forGetter(Slotted::index),
                ItemStack.CODEC.fieldOf("stack").forGetter(Slotted::stack)
        ).apply(instance, Slotted::new));
    }

    public static final Codec<Grave> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            UUIDUtil.CODEC.fieldOf("owner").forGetter(Grave::owner),
            UUIDUtil.CODEC.fieldOf("id").forGetter(Grave::id),
            Slotted.CODEC.listOf().optionalFieldOf("layout", List.of()).forGetter(Grave::layout)
    ).apply(instance, Grave::new));

    // Where everything is now (copies): called as the player dies, before anything is dropped
    public static List<Slotted> layoutOf(Player player)
    {
        List<Slotted> layout = new ArrayList<>();
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
        {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) layout.add(new Slotted(Slotted.INVENTORY, i, stack.copy()));
        }
        for (ExtraSlots.SlotItem item : ExtraSlots.items(player))
        {
            layout.add(new Slotted(item.slot(), item.index(), item.stack().copy()));
        }
        return layout;
    }

    // Gives the owner back what the book held: each item into the slot it was in when they died, if that slot is
    // empty now and the book still has it (some may have been taken out since), and the rest into the inventory
    // (or at their feet when it's full). `items` is everything taken out of the book; it's used up.
    public void restore(ServerPlayer player, List<ItemStack> items)
    {
        Inventory inventory = player.getInventory();
        for (Slotted slotted : layout)
        {
            ItemStack taken = take(items, slotted.stack());
            if (taken.isEmpty()) continue;
            boolean placed;
            if (slotted.slot().equals(Slotted.INVENTORY))
            {
                placed = slotted.index() < inventory.getContainerSize() && inventory.getItem(slotted.index()).isEmpty();
                if (placed) inventory.setItem(slotted.index(), taken);
            }
            else
            {
                placed = ExtraSlots.put(player, slotted.slot(), slotted.index(), taken);
            }
            if (!placed) items.add(taken);
        }
        for (ItemStack rest : items) StorageInteractions.giveToPlayer(player, rest);
        items.clear();
    }

    // Up to want's count of the same item (components too) out of the list, as one stack
    private static ItemStack take(List<ItemStack> items, ItemStack want)
    {
        ItemStack taken = ItemStack.EMPTY;
        int needed = want.getCount();
        for (ItemStack stack : items)
        {
            if (needed <= 0) break;
            if (stack.isEmpty() || !ItemStack.isSameItemSameComponents(stack, want)) continue;
            int amount = Math.min(needed, stack.getCount());
            if (taken.isEmpty()) taken = stack.copyWithCount(amount);
            else taken.grow(amount);
            stack.shrink(amount);
            needed -= amount;
        }
        items.removeIf(ItemStack::isEmpty);
        return taken;
    }
}
