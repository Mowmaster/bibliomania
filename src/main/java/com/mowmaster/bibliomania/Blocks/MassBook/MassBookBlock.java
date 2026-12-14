package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Book.PickupableBook;
import com.mowmaster.mowlib.filter.HeldFilters;
import com.mowmaster.mowlib.paging.PageArrows;
import com.mowmaster.mowlib.storage.StorageInteractions;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jetbrains.annotations.NotNull;

// A Mass Book: one kind of item, lots of it (MassContents). Made from a storage book and a barrel (MassBookRecipe);
// holds its cover's base amount times the storage book's metal tier (x1 to x4). The same item with different
// components (damage, enchantments, potion type...) is kept as separate variants that share the capacity, so even
// tools and potions can be stored by the thousand. Placed, it works like the other storage books:
// - the corner arrows (or the page keys) step through its variants; the selected one spins above the book
// - right-click with its item (any variant; an empty book takes anything): stores the stack
// - left-click: takes 1, sneak + left-click a stack (unstackable items come out one at a time)
// - sneak + right-click with an empty hand: picks it up, contents and all
// - a MowLib filter in the offhand + right-click puts the filter in; the Filter Tool + left-click takes it out
// It shares BookBlock's shape, thickness, waterlogging and placement; its block entity is its own.
public class MassBookBlock extends BookBlock
{
    private static final PageArrows ARROWS = PageArrows.BOOK_CORNERS;
    private static final int SHIFT_EXTRACT = 64;

    // How many items the book holds before its tier multiplier
    private final int baseCapacity;

    public MassBookBlock(Properties properties, int baseCapacity)
    {
        // BookBlock's page settings aren't used
        super(properties, 1, 1);
        this.baseCapacity = baseCapacity;
    }

    public int baseCapacity()
    {
        return baseCapacity;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new MassBookBlockEntity(pos, state);
    }

    // BookBlock's paged storage isn't used: these keep its own clicks from doing anything here
    @Override
    public boolean accepts(ItemResource resource)
    {
        return false;
    }

    @Override
    protected boolean allowsManualInsert()
    {
        return false;
    }

    // What any Mass Book takes: anything but Bibliomania's books (no books inside books)
    public static boolean storable(ItemResource resource)
    {
        return !resource.isEmpty() && !(resource.getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                && blockItem.getBlock() instanceof BookBlock);
    }

    // ---- Right-click: arrows, filter, put in ----

    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof MassBookBlockEntity book)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        int turn = ARROWS.arrowAt(state.getValue(FACING), hitResult);
        if (turn != 0)
        {
            if (!level.isClientSide())
            {
                book.turnPage(turn);
                PageArrows.playTurnSound(level, pos);
            }
            return InteractionResult.SUCCESS;
        }
        if (hand == InteractionHand.MAIN_HAND && HeldFilters.isFilter(player.getOffhandItem()))
        {
            if (!level.isClientSide() && book.insertFilter(player.getOffhandItem()))
            {
                level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 1.2f);
            }
            return InteractionResult.SUCCESS;
        }
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel)
        {
            int inserted = book.insert(stack);
            if (inserted > 0)
            {
                stack.consume(inserted, player); // creative players keep their stack
                level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 1f);
            }
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel serverLevel) PickupableBook.pickUp(serverLevel, pos, player);
        return InteractionResult.SUCCESS;
    }

    // ---- Left-click: take out (survival attack; creative breaks instantly, so onDestroyedByPlayer, as BookBlock) ----

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player)
    {
        if (level instanceof ServerLevel serverLevel) extract(serverLevel, pos, player);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack toolStack,
                                       boolean willHarvest, FluidState fluid)
    {
        if (player.isCreative() && level instanceof ServerLevel serverLevel) extract(serverLevel, pos, player);
        return false;
    }

    private void extract(ServerLevel level, BlockPos pos, Player player)
    {
        if (!(level.getBlockEntity(pos) instanceof MassBookBlockEntity book)) return;
        if (StorageInteractions.removeFilter(player, book)) return;
        ItemStack taken = book.extractSelected(player.isShiftKeyDown() ? SHIFT_EXTRACT : 1);
        if (taken.isEmpty()) return;
        StorageInteractions.giveToPlayer(player, taken);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1f);
    }
}
