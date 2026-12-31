package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Items.LibraryToolEvents;
import net.minecraft.util.TriState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

// Sneaking with an item in hand makes vanilla skip a block's own right-click (the item gets it instead: planks would be
// placed against the book). On a placed Crafting Book, sneak + right-click with an item puts the whole held stack into
// the cell (CraftingBookBlock#useItemOn; a plain right-click puts in one), so the book must get that click.
// TriState.TRUE: use the block whatever vanilla would do. The library's tools (Bone Folder, Quill...) keep their clicks.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class CraftingBookEvents
{
    private CraftingBookEvents() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (!event.getEntity().isShiftKeyDown() || event.getItemStack().isEmpty() || LibraryToolEvents.isTool(event.getItemStack())) return;
        if (!(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof CraftingBookBlock)) return;
        event.setUseBlock(TriState.TRUE);
    }
}
