package com.mowmaster.bibliomania.Blocks.Requestor;

import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneControllable;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import com.mowmaster.bibliomania.ServerConfig;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import org.jetbrains.annotations.Nullable;
import com.mowmaster.mowlib.items.tools.FilterToolItem;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.Library.LibraryCosts;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;

// What the Patterned Storage Requestor and the Storage Dispenser share. Both are DispenserBlocks underneath, which
// gives them the dispenser's own workings: FACING (all six ways, the front towards the player placing it), the
// redstone pulse (a rising signal sets TRIGGERED and schedules a tick 4 ticks later, which calls dispenseFrom; each
// block overrides dispenseFrom with its own job), and turning with structure rotation.
// Their grid face (RequestorGrid) holds the pattern:
// - right-click a cell with an item: the cell is set to it, its stack size the count (the dispenser: always 1)
// - right-click a set cell with an empty hand: cleared
// - the page keys while looking at a cell: one more or fewer (sneaking: 8); Requestor only, see its block entity
// - right-click with MowLib's Filter Tool: fuzzy matching (the default: stored items at any damage count) or exact
// The Librarian's Seal locks the pattern. The Bookbinder's Bone Folder turns the block to face another way.
// Its redstone mode (RedstoneMode, switched with the Redstone Controller) says when it works:
// - DEFAULT: on a redstone pulse, as a Dispenser (DispenserBlock#tick, 4 ticks after the signal comes on)
// - TOGGLED: every interval (ServerConfig [library] redstoneInterval) while it has no signal
// - PULSED: every interval while it has one
// "Has a signal" is the dispenser's own TRIGGERED property, which DispenserBlock keeps up to date (a signal into the
// block, or into the block above it, as for any Dispenser).
public abstract class PatternDispenserBlock extends DispenserBlock
{
    protected PatternDispenserBlock(Properties properties)
    {
        super(properties);
    }

    // ---- Redstone modes ----

    private static RedstoneMode mode(Level level, BlockPos pos)
    {
        return level.getBlockEntity(pos) instanceof RedstoneControllable modal ? modal.redstoneMode(Direction.UP) : RedstoneMode.DEFAULT;
    }

    // The pulse's own job (scheduled by DispenserBlock when a signal comes on): only in the default mode
    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random)
    {
        if (mode(level, pos) == RedstoneMode.DEFAULT) super.tick(state, level, pos, random);
    }

    // The timed modes: a server ticker that works every interval while (un)powered. (Spread over the interval by the
    // block's position, so a wall of them doesn't all work on the same tick.)
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    {
        if (level.isClientSide()) return null;
        return (tickLevel, pos, tickState, blockEntity) -> timedTick((ServerLevel) tickLevel, pos, tickState);
    }

    private void timedTick(ServerLevel level, BlockPos pos, BlockState state)
    {
        RedstoneMode mode = mode(level, pos);
        if (mode == RedstoneMode.DEFAULT) return;
        if (Math.floorMod(level.getGameTime() + pos.asLong(), ServerConfig.libraryRedstoneInterval()) != 0) return;
        boolean powered = state.getValue(TRIGGERED);
        if (mode == RedstoneMode.TOGGLED ? !powered : powered) dispenseFrom(level, state, pos);
    }

    // The pattern's block entity at pos, or null
    private static PatternHolder holder(Level level, BlockPos pos)
    {
        return level.getBlockEntity(pos) instanceof PatternHolder holder ? holder : null;
    }

    public static int cellAt(BlockState state, BlockHitResult hit, PatternHolder holder)
    {
        Direction facing = state.getValue(FACING);
        return RequestorGrid.cellAt(facing, hit, holder.pattern().size());
    }

    // ---- Setting the pattern ----

    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        PatternHolder holder = holder(level, pos);
        if (stack.isEmpty() || holder == null) return InteractionResult.TRY_WITH_EMPTY_HAND;
        // A library out of knowledge (LibraryCosts): its blocks can't be used
        if (holder instanceof LibraryMember member && LibraryCosts.blocked(level, member, pos, player)) return InteractionResult.SUCCESS;
        // MowLib's Filter Tool, anywhere on the block: switches between fuzzy (any damage) and exact matching
        if (stack.getItem() instanceof FilterToolItem)
        {
            if (holder instanceof LibraryMember member && member.isLocked()) return locked(level, player);
            if (!level.isClientSide())
            {
                boolean exact = holder.pattern().toggleExact();
                player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".requestor." + (exact ? "match_exact" : "match_fuzzy")));
                level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.6f, exact ? 0.55f : 0.5f);
            }
            return InteractionResult.SUCCESS;
        }
        int cell = cellAt(state, hitResult, holder);
        if (cell < 0) return InteractionResult.PASS;
        if (holder instanceof LibraryMember member && member.isLocked()) return locked(level, player);
        if (!level.isClientSide())
        {
            holder.pattern().set(cell, stack);
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    // Never opens the dispenser's screen (DispenserBlock would): an empty hand clears the cell clicked
    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        PatternHolder holder = holder(level, pos);
        if (holder == null || !player.getMainHandItem().isEmpty()) return InteractionResult.PASS;
        if (holder instanceof LibraryMember member && LibraryCosts.blocked(level, member, pos, player)) return InteractionResult.SUCCESS;
        int cell = cellAt(state, hitResult, holder);
        if (holder.pattern().item(cell).isEmpty()) return InteractionResult.PASS;
        if (holder instanceof LibraryMember member && member.isLocked()) return locked(level, player);
        if (!level.isClientSide())
        {
            holder.pattern().clear(cell);
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult locked(Level level, Player player)
    {
        if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".library.locked"));
        return InteractionResult.SUCCESS;
    }
}
