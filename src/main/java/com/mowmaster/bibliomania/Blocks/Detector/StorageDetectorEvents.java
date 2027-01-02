package com.mowmaster.bibliomania.Blocks.Detector;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Items.LibraryToolEvents;
import com.mowmaster.mowlib.util.LeftClickCooldown;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.minecraft.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

// The Storage Detector's clicks that need events (StorageDetectorBlock has the rest):
// - sneak + right-click with an item: vanilla skips the block's own right-click when sneaking with something in hand,
//   but on a detector it must reach the block (the count goes up by 10). TriState.TRUE: use the block whatever vanilla
//   would do. The library tools (LibraryToolEvents) are left alone: they never use the block.
// - left-click a face that watches an item: one fewer (sneaking: 10). Cancelled on both sides so it doesn't start
//   mining; with a pickaxe in hand it isn't cancelled, and the detector is mined as normal.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class StorageDetectorEvents
{
    private StorageDetectorEvents() {}

    @SubscribeEvent
    public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event)
    {
        if (!event.getEntity().isShiftKeyDown() || event.getItemStack().isEmpty() || LibraryToolEvents.isTool(event.getItemStack())) return;
        if (!(event.getLevel().getBlockState(event.getPos()).getBlock() instanceof StorageDetectorBlock)) return;
        event.setUseBlock(TriState.TRUE);
    }

    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event)
    {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        Level level = event.getLevel();
        Direction face = event.getFace();
        if (face == null || !(level.getBlockEntity(event.getPos()) instanceof StorageDetectorBlockEntity detector) || detector.item(face).isEmpty()) return;
        Player player = event.getEntity();
        // The right tool to mine it (a pickaxe, or anything else that mines stone: its minecraft:tool component) mines it
        if (player.getMainHandItem().isCorrectToolForDrops(level.getBlockState(event.getPos()))) return;
        event.setCanceled(true);
        // Held down, a click comes every tick: only at right-click's pace (MowLib LeftClickCooldown)
        if (!LeftClickCooldown.ready(player, level)) return;
        if (level instanceof ServerLevel serverLevel) StorageDetectorBlock.leftClick(serverLevel, event.getPos(), player, face);
    }
}
