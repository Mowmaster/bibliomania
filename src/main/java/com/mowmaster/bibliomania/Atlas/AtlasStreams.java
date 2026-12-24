package com.mowmaster.bibliomania.Atlas;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.ServerConfig;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

// The full Atlas map's tiles (ClientSide/AtlasScreen), sent a little at a time on the server, nearest first, so
// opening it on a well-explored Atlas doesn't send (and make the client take in) everything at once:
// - opening the map (AtlasPayloads.RequestAll) starts a stream for that player: every explored chunk of the Atlas's
//   layer, sorted by distance from where the map is looking
// - each server tick, up to ServerConfig [atlas] mapTilesPerTick of them go out (the ones round the view first, so
//   what's on screen fills in straight away, then the map grows outwards)
// - moving the map far (another RequestAll for the same Atlas and layer) re-sorts what's left round the new view; a
//   finished stream is kept (empty) until the map closes, so that doesn't start over
// - closing the map (AtlasPayloads.StopAll), logging out, changing dimension or no longer carrying the Atlas ends it
public final class AtlasStreams
{
    private AtlasStreams() {}

    // One player's stream: which Atlas, where, and the chunks still to send, sorted farthest first (the nearest is
    // taken off the end of the list, which costs nothing)
    private record Stream(UUID atlas, ResourceKey<Level> dimension, int layer, List<Long> remaining) {}

    private static final Map<UUID, Stream> STREAMS = new HashMap<>();

    // Starts a stream round (chunkX, chunkZ), or re-centres the player's stream of the same Atlas and layer there
    public static void start(ServerLevel level, ServerPlayer player, UUID atlas, int layer, int chunkX, int chunkZ)
    {
        Stream stream = STREAMS.get(player.getUUID());
        if (stream == null || !stream.atlas().equals(atlas) || !stream.dimension().equals(level.dimension()) || stream.layer() != layer)
        {
            List<Long> chunks = new ArrayList<>(AtlasSavedData.get(level).tiles(atlas, layer).keySet());
            stream = new Stream(atlas, level.dimension(), layer, chunks);
            STREAMS.put(player.getUUID(), stream);
        }
        // Comparator.comparingLong(...).reversed(): by distance, largest first
        stream.remaining().sort(Comparator.comparingLong((Long chunk) -> distance(chunk, chunkX, chunkZ)).reversed());
    }

    public static void stop(ServerPlayer player, UUID atlas)
    {
        Stream stream = STREAMS.get(player.getUUID());
        if (stream != null && stream.atlas().equals(atlas)) STREAMS.remove(player.getUUID());
    }

    private static long distance(long chunk, int chunkX, int chunkZ)
    {
        long dx = AtlasSavedData.chunkX(chunk) - chunkX, dz = AtlasSavedData.chunkZ(chunk) - chunkZ;
        return dx * dx + dz * dz;
    }

    @SubscribeEvent
    public static void onServerTick(ServerTickEvent.Post event)
    {
        if (STREAMS.isEmpty()) return;
        MinecraftServer server = event.getServer();
        int perTick = ServerConfig.atlasMapTilesPerTick();
        // An Iterator, so ended streams can be removed while going through the map
        Iterator<Map.Entry<UUID, Stream>> streams = STREAMS.entrySet().iterator();
        while (streams.hasNext())
        {
            Map.Entry<UUID, Stream> entry = streams.next();
            Stream stream = entry.getValue();
            ServerPlayer player = server.getPlayerList().getPlayer(entry.getKey());
            if (player == null || !(player.level() instanceof ServerLevel level) || !level.dimension().equals(stream.dimension())
                    || !AtlasItem.carries(player, stream.atlas()))
            {
                streams.remove();
                continue;
            }
            if (stream.remaining().isEmpty()) continue;
            // The tiles as they are now (anything explored since the stream started is sent as it is now)
            Map<Long, byte[]> tiles = AtlasSavedData.get(level).tiles(stream.atlas(), stream.layer());
            List<AtlasPayloads.Tile> batch = new ArrayList<>();
            while (batch.size() < perTick && !stream.remaining().isEmpty())
            {
                long chunk = stream.remaining().removeLast();
                byte[] tile = tiles.get(chunk);
                if (tile != null) batch.add(new AtlasPayloads.Tile(chunk, tile.clone()));
            }
            if (!batch.isEmpty())
            {
                PacketDistributor.sendToPlayer(player, new AtlasPayloads.Tiles(stream.atlas(), stream.dimension(), stream.layer(), false, batch));
            }
        }
    }

    @SubscribeEvent
    public static void onLogout(PlayerEvent.PlayerLoggedOutEvent event)
    {
        STREAMS.remove(event.getEntity().getUUID());
    }
}
