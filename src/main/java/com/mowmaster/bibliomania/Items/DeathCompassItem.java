package com.mowmaster.bibliomania.Items;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Book.BookBlockEntity;
import com.mowmaster.bibliomania.Blocks.Book.GraveMarker;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.LodestoneTracker;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;

// The Death Compass: given when a player respawns after the free grave placed their Book of Death
// (EventHandlers/DeathBookHandler). It points at the book and is gone once the book is:
// - picking the book up (or anything else removing it) takes it out of the owner's inventory (removeFrom)
// - while it's in any inventory, every second it checks the book (when that spot is loaded) and vanishes if it's gone
// The needle: vanilla's compass item model property reads the minecraft:lodestone_tracker component of any item, so
// this item's model (assets/bibliomania/items/death_compass.json) is the compass's, pointed by a tracker that isn't
// tied to a lodestone (tracked = false: it never checks for one). The grave is in bibliomania:grave.
public class DeathCompassItem extends Item
{
    private static final int CHECK_TICKS = 20;

    public DeathCompassItem(Properties properties)
    {
        super(properties);
    }

    public static ItemStack create(GraveMarker grave)
    {
        ItemStack stack = new ItemStack(ItemRegistry.DEATH_COMPASS.get());
        stack.set(DataComponentRegistry.GRAVE.get(), grave);
        stack.set(DataComponents.LODESTONE_TRACKER, new LodestoneTracker(Optional.of(grave.pos()), false));
        return stack;
    }

    // Takes every Death Compass for this grave out of the player's inventory
    public static void removeFrom(ServerPlayer player, UUID graveId)
    {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++)
        {
            if (pointsAt(inventory.getItem(i), graveId)) inventory.setItem(i, ItemStack.EMPTY);
        }
    }

    private static boolean pointsAt(ItemStack stack, UUID graveId)
    {
        GraveMarker grave = stack.get(DataComponentRegistry.GRAVE.get());
        return grave != null && grave.id().equals(graveId);
    }

    @Override
    public void inventoryTick(ItemStack stack, ServerLevel level, Entity entity, @Nullable EquipmentSlot slot)
    {
        super.inventoryTick(stack, level, entity, slot);
        if (entity.tickCount % CHECK_TICKS != 0) return;
        GraveMarker grave = stack.get(DataComponentRegistry.GRAVE.get());
        if (grave == null) return;
        ServerLevel graveLevel = level.getServer().getLevel(grave.pos().dimension());
        BlockPos pos = grave.pos().pos();
        // Only when the book's chunk is loaded: an unloaded spot says nothing about the book
        if (graveLevel == null || !graveLevel.isLoaded(pos)) return;
        if (graveLevel.getBlockEntity(pos) instanceof BookBlockEntity book && book.isGrave(grave.id())) return;
        stack.setCount(0);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, tooltip, flag);
        GraveMarker grave = stack.get(DataComponentRegistry.GRAVE.get());
        if (grave == null) return;
        BlockPos pos = grave.pos().pos();
        tooltip.accept(Component.translatable("tooltip." + BibliomaniaReferences.MODID + ".death_compass",
                pos.getX(), pos.getY(), pos.getZ(), grave.pos().dimension().identifier().toString()).withStyle(ChatFormatting.GRAY));
    }
}
