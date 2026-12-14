package com.mowmaster.bibliomania.Blocks.Deposit;

import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import com.mowmaster.mowlib.util.LeftClickCooldown;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.transport.TransportType;
import com.mowmaster.mowlib.transport.TransportTypes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.transfer.resource.Resource;

// Hoppers, copper golems, pipes and cables can put every transport type (items, fluids, energy, experience...) into
// a Storage Deposit, from every side: it goes into its library's books of that type. Nothing comes out.
// A Storage Access Point is the same, but things can be taken out too.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class StorageDepositEvents
{
    private StorageDepositEvents() {}

    @SubscribeEvent
    public static void registerCapabilities(RegisterCapabilitiesEvent event)
    {
        for (TransportType<?> type : TransportTypes.REGISTRY) register(event, type);
    }

    // Left-click with a container in the main hand: filled from the library (StorageDepositBlock#fillHeld). An event,
    // as for the storage books, so it can be cancelled on both sides and the block isn't mined.
    @SubscribeEvent
    public static void onLeftClickBlock(PlayerInteractEvent.LeftClickBlock event)
    {
        if (event.getAction() != PlayerInteractEvent.LeftClickBlock.Action.START) return;
        Level level = event.getLevel();
        if (!(level.getBlockState(event.getPos()).getBlock() instanceof StorageDepositBlock)) return;
        Player player = event.getEntity();
        if (LibraryDeposit.heldContainer(player, InteractionHand.MAIN_HAND) == null) return;
        event.setCanceled(true);
        // Held down, a click comes every tick: only at right-click's pace (MowLib LeftClickCooldown)
        if (!LeftClickCooldown.ready(player, level)) return;
        if (level instanceof ServerLevel serverLevel) StorageDepositBlock.fillHeld(serverLevel, event.getPos(), player);
    }

    private static <R extends Resource> void register(RegisterCapabilitiesEvent event, TransportType<R> type)
    {
        type.registerBlockCapability(event, libBlockEntityRegistry.STORAGE_DEPOSIT.get(), (deposit, side) -> deposit.inputHandler(type));
        // The Storage Access Point: in and out
        type.registerBlockCapability(event, libBlockEntityRegistry.STORAGE_ACCESS_POINT.get(), (point, side) -> point.accessHandler(type));
    }
}
