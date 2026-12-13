package com.mowmaster.bibliomania.Blocks.Book;

import com.mowmaster.bibliomania.EventHandlers.DeathBookHandler;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.item.ItemResource;

import java.util.List;

// The gravestone book, placed where a player died holding everything they dropped (see DeathBookHandler): always,
// as a free grave (ServerConfig [death_book] freeGrave, the default), or only when they carried one. Items can only be
// taken out, page by page, or all at once by picking it up (see pickUp).
public class DeathBookBlock extends BookBlock
{
    // A full inventory plus armour, offhand and the player's head fits with room to spare
    public static final int PAGES = 64;
    public static final int PAGE_CAPACITY = 64;

    public DeathBookBlock(Properties properties)
    {
        super(properties, PAGE_CAPACITY, PAGES);
    }

    // Everything a player can drop, other books included
    @Override
    public boolean accepts(ItemResource resource)
    {
        return true;
    }

    @Override
    protected boolean allowsManualInsert()
    {
        return false;
    }

    // Picked up (sneak + right-click with an empty hand, or MowLib's pick-up key):
    // - a free grave (ServerConfig [death_book] freeGrave, see Grave): the book is gone, with a door-breaking crash;
    //   its owner gets every item back in the slot it was in, anyone else sees it all spill out. The Death Compass goes.
    // - a carried Book of Death: whatever is left spills out and the empty book comes back, ready for next time
    @Override
    public void pickUp(ServerLevel level, BlockPos pos, BlockState state, BookBlockEntity book, Player player)
    {
        Grave grave = book.getGrave();
        List<ItemStack> items = book.takeEverything();
        if (grave == null)
        {
            for (ItemStack stack : items) Containers.dropItemStack(level, pos.getX(), pos.getY() + 0.5, pos.getZ(), stack);
            super.pickUp(level, pos, state, book, player);
            return;
        }

        book.markPickedUp();
        level.removeBlock(pos, false);
        if (player instanceof ServerPlayer owner && owner.getUUID().equals(grave.owner())) grave.restore(owner, items);
        else for (ItemStack stack : items) Containers.dropItemStack(level, pos.getX(), pos.getY() + 0.5, pos.getZ(), stack);
        level.playSound(null, pos, SoundEvents.ZOMBIE_BREAK_WOODEN_DOOR, SoundSource.BLOCKS, 1f, 1f);
        DeathBookHandler.graveGone(level, grave);
    }
}
