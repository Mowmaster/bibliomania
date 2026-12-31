package com.mowmaster.bibliomania.Blocks.Crafter;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookItem;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

// The Storage Crafter: a library member (touching the library, or linked with the Librarian's Quill) that crafts with
// the library's Crafting Books on a redstone signal (StorageCrafterBlockEntity). Like the Storage Detector, each of its
// six faces works on its own:
// - right-click a face with a Crafting Book (one that's in the library, on a Bookcase): that face crafts with it; the
//   face shows what it makes (a crafting table in its corner, as on a Card Catalog drawer) and how many times the
//   library can supply it ("?" while the book isn't in the library)
// - sneak + right-click a face with an empty hand: it's cleared; right-click it with an empty hand: what it does
// - a redstone pulse: every set face crafts once into the library; held on: again every interval until it goes off
// The Librarian's Seal locks its faces. POWERED: the signal it last saw (its strips light up).
public class StorageCrafterBlock extends Block implements EntityBlock
{
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

    public StorageCrafterBlock(Properties properties)
    {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(POWERED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(POWERED);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new StorageCrafterBlockEntity(pos, state);
    }

    // Server ticks: the signal, timed crafts and the counts (in the block entity)
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    {
        if (level.isClientSide() || type != libBlockEntityRegistry.STORAGE_CRAFTER.get()) return null;
        return (tickLevel, pos, tickState, blockEntity) -> ((StorageCrafterBlockEntity) blockEntity).serverTick((ServerLevel) tickLevel);
    }

    // A Crafting Book on a face: that face crafts with it from now on
    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        if (!(stack.getItem() instanceof CraftingBookItem) || !(level.getBlockEntity(pos) instanceof StorageCrafterBlockEntity crafter))
        {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (crafter.isLocked()) return locked(level, player);
        if (!level.isClientSide())
        {
            Direction face = hitResult.getDirection();
            // The drawer a Card Catalog would get from this book (and the book's bibliomania:book_id, given now if it
            // has none: `stack` is the real held book on the server)
            DrawerEntry entry = DrawerEntry.from(stack);
            if (entry == null) return InteractionResult.SUCCESS;
            crafter.setFace(face, entry);
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1f, 1f);
            player.sendOverlayMessage(crafter.describe(face));
        }
        return InteractionResult.SUCCESS;
    }

    // Empty hand: sneak to clear the face, or just say what it does
    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof StorageCrafterBlockEntity crafter)) return InteractionResult.PASS;
        Direction face = hitResult.getDirection();
        if (crafter.face(face) == null) return InteractionResult.PASS;
        if (player.isShiftKeyDown())
        {
            if (crafter.isLocked()) return locked(level, player);
            if (!level.isClientSide())
            {
                crafter.setFace(face, null);
                level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1f, 1f);
            }
            return InteractionResult.SUCCESS;
        }
        if (!level.isClientSide()) player.sendOverlayMessage(crafter.describe(face));
        return InteractionResult.SUCCESS;
    }

    private static InteractionResult locked(Level level, Player player)
    {
        if (!level.isClientSide()) player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".library.locked"));
        return InteractionResult.SUCCESS;
    }
}
