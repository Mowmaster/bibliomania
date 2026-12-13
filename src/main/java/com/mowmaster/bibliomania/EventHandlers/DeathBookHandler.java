package com.mowmaster.bibliomania.EventHandlers;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Book.BookBlockEntity;
import com.mowmaster.bibliomania.Blocks.Book.DeathBookBlock;
import com.mowmaster.bibliomania.Blocks.BlockRegistry;
import com.mowmaster.mowlib.storage.CBBulkItemHandler;
import com.mowmaster.mowlib.storage.StorageInteractions;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemLore;
import net.minecraft.world.item.component.ResolvableProfile;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import com.mowmaster.bibliomania.ServerConfig;
import com.mowmaster.bibliomania.Blocks.Book.Grave;
import com.mowmaster.bibliomania.Blocks.Book.GraveMarker;
import com.mowmaster.bibliomania.Items.DeathCompassItem;
import net.minecraft.core.GlobalPos;
import org.jetbrains.annotations.Nullable;

import java.util.Collection;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

// When a player dies, a Book of Death is placed where they died and everything they dropped goes into it, along with
// their head (its lore is the death message). Whatever doesn't fit is dropped as normal. Curios' slots are in the
// drops too: Curios adds them to LivingDropsEvent at HIGHEST, before this runs.
// - Free grave (ServerConfig [death_book] freeGrave, the default): always, with no book needed. The book remembers
//   whose it is and where each item was (Grave), its owner sees a beam over it (ClientSide/GraveBeams), and gets a
//   Death Compass when they respawn (PlayerAttachments.PENDING_GRAVE).
// - Otherwise: only when the player carries a Book of Death, which is used.
// @EventBusSubscriber registers every static @SubscribeEvent method here; NeoForge picks the game event bus because
// these are game events, not mod lifecycle events.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public class DeathBookHandler
{
    // How far up from where the player died to look for room for the book
    private static final int SEARCH_UP = 8;

    // Where each dying player's items were, from LivingDeathEvent (before anything is dropped) to LivingDropsEvent
    // (the same tick), by player UUID
    private static final Map<UUID, List<Grave.Slotted>> LAYOUTS = new HashMap<>();

    // LOWEST, so a death another mod cancels has been cancelled already (cancelled events don't reach this)
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event)
    {
        if (event.getEntity() instanceof ServerPlayer player && ServerConfig.deathFreeGrave())
        {
            LAYOUTS.put(player.getUUID(), Grave.layoutOf(player));
        }
    }

    // LOWEST so other mods (e.g. ones that keep certain items) have changed the drops first
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onPlayerDrops(LivingDropsEvent event)
    {
        if (!(event.getEntity() instanceof ServerPlayer player)) return;
        ServerLevel level = (ServerLevel) player.level();
        Collection<ItemEntity> drops = event.getDrops();
        List<Grave.Slotted> layout = LAYOUTS.remove(player.getUUID());

        boolean free = ServerConfig.deathFreeGrave();
        ItemEntity bookDrop = free ? null : findDeathBook(drops);
        if (free ? drops.isEmpty() : bookDrop == null) return; // free: nothing dropped (keepInventory), no grave

        BlockPos pos = findSpot(level, player.blockPosition());
        if (pos == null) return; // nowhere to put it: everything drops as normal

        boolean water = level.getFluidState(pos).getType() == Fluids.WATER;
        BlockState state = BlockRegistry.DEATH_BOOK.get().defaultBlockState()
                .setValue(BookBlock.FACING, player.getDirection())
                .setValue(BookBlock.WATERLOGGED, water);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        if (!(level.getBlockEntity(pos) instanceof BookBlockEntity book)) return;

        // The book used is taken out of the drops (it's the block now)
        if (bookDrop != null)
        {
            bookDrop.getItem().shrink(1);
            if (bookDrop.getItem().isEmpty()) drops.remove(bookDrop);
        }

        CBBulkItemHandler items = book.getItems();
        // MowLib's StorageInteractions.insertStack: pages already holding the same item first, then empty ones
        StorageInteractions.insertStack(items, playerHead(player), false);

        // An Iterator lets us remove entries from the collection while looping over it
        Iterator<ItemEntity> iterator = drops.iterator();
        while (iterator.hasNext())
        {
            ItemStack stack = iterator.next().getItem();
            int inserted = StorageInteractions.insertStack(items, stack, false);
            stack.shrink(inserted); // the drop keeps whatever didn't fit
            if (stack.isEmpty()) iterator.remove();
        }
        book.setPage(0);

        if (free)
        {
            Grave grave = new Grave(player.getUUID(), UUID.randomUUID(), layout == null ? List.of() : layout);
            book.setGrave(grave);
            // Copied to the respawned player (copyOnDeath), who gets the compass in onRespawn
            player.setData(PlayerAttachments.PENDING_GRAVE, Optional.of(new GraveMarker(GlobalPos.of(level.dimension(), pos), grave.id())));
        }
    }

    // Back from death: the Death Compass for the grave placed when they died, if it's still there
    @SubscribeEvent
    public static void onRespawn(PlayerEvent.PlayerRespawnEvent event)
    {
        if (event.isEndConquered() || !(event.getEntity() instanceof ServerPlayer player)) return;
        Optional<GraveMarker> pending = player.getData(PlayerAttachments.PENDING_GRAVE);
        if (pending.isEmpty()) return;
        player.setData(PlayerAttachments.PENDING_GRAVE, Optional.empty());
        StorageInteractions.giveToPlayer(player, DeathCompassItem.create(pending.get()));
    }

    // A free grave was picked up or removed: its owner's Death Compass goes (if they're online; one in a chest, or of
    // an offline player, goes the next time it's in an inventory near the grave: DeathCompassItem#inventoryTick), and
    // a compass still waiting for the respawn isn't given
    public static void graveGone(ServerLevel level, Grave grave)
    {
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(grave.owner());
        if (owner == null) return;
        DeathCompassItem.removeFrom(owner, grave.id());
        Optional<GraveMarker> pending = owner.getData(PlayerAttachments.PENDING_GRAVE);
        if (pending.isPresent() && pending.get().id().equals(grave.id())) owner.setData(PlayerAttachments.PENDING_GRAVE, Optional.empty());
    }

    @Nullable
    private static ItemEntity findDeathBook(Collection<ItemEntity> drops)
    {
        for (ItemEntity drop : drops)
        {
            if (drop.getItem().getItem() instanceof BlockItem blockItem && blockItem.getBlock() instanceof DeathBookBlock)
            {
                return drop;
            }
        }
        return null;
    }

    // The first replaceable block (air, water, grass...) at or above where the player died, kept inside the world
    // (a player who fell into the void gets the book at the bottom of the world)
    @Nullable
    private static BlockPos findSpot(ServerLevel level, BlockPos deathPos)
    {
        int y = Mth.clamp(deathPos.getY(), level.getMinY(), level.getMaxY());
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos(deathPos.getX(), y, deathPos.getZ());
        for (int i = 0; i <= SEARCH_UP && pos.getY() <= level.getMaxY(); i++)
        {
            if (level.getBlockState(pos).canBeReplaced()) return pos.immutable();
            pos.move(0, 1, 0);
        }
        return null;
    }

    // The player's head, with the death message as its lore
    private static ItemStack playerHead(ServerPlayer player)
    {
        ItemStack head = new ItemStack(Items.PLAYER_HEAD);
        head.set(DataComponents.PROFILE, ResolvableProfile.createResolved(player.getGameProfile()));
        Component message = player.getCombatTracker().getDeathMessage().copy().withStyle(ChatFormatting.DARK_RED);
        head.set(DataComponents.LORE, new ItemLore(List.of(message)));
        return head;
    }
}
