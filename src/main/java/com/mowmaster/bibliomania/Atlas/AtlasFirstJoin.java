package com.mowmaster.bibliomania.Atlas;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.EventHandlers.PlayerAttachments;
import com.mowmaster.bibliomania.Items.ItemRegistry;
import com.mowmaster.bibliomania.ServerConfig;
import com.mowmaster.mowlib.storage.StorageInteractions;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.item.ItemStack;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

// A new player's Atlas (ServerConfig [atlas] giveOnFirstJoin, on by default): given the first time they join a world.
// "First time" is a player who has never played here (no play time yet). The player is marked
// (PlayerAttachments.GOT_ATLAS) either way, so players already in a world before this setting existed don't get one
// later, and nobody gets a second.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class AtlasFirstJoin
{
    private AtlasFirstJoin() {}

    @SubscribeEvent
    public static void onLogIn(PlayerEvent.PlayerLoggedInEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player) || player.getData(PlayerAttachments.GOT_ATLAS)) return;
        player.setData(PlayerAttachments.GOT_ATLAS, true);
        // getStats: the player's statistics; PLAY_TIME counts ticks played in this world
        boolean newPlayer = player.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0;
        if (newPlayer && ServerConfig.atlasOnFirstJoin()) StorageInteractions.giveToPlayer(player, new ItemStack(ItemRegistry.ATLAS.get()));
    }
}
