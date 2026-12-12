package com.mowmaster.bibliomania.Blocks.Bookcase;

import com.mowmaster.mowlib.block.HorizontalFacing;
import com.mowmaster.bibliomania.Atlas.AtlasItem;
import com.mowmaster.bibliomania.BibliomaniaTags;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLockable;
import com.mowmaster.mowlib.paging.IPagedStorageItem;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.registry.MowLibDataComponents;
import com.mowmaster.mowlib.storage.StorageInteractions;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import java.util.ArrayList;
import java.util.List;
import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookItem;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.tint.IColorableBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

// A Bookcase: two shelves of three Bibliomania books each (slots 0-2 the top shelf, 3-5 the bottom; each shelf's books
// stand from its left end as seen from the front, as thick as they are: see slotAt). The books keep working while shelved (ShelvedBook#shelfTick), and hoppers, pipes and copper
// golems reach all their storage as one block: items into the item books, fluids into Books of Fluids, and so on,
// the first book first (BookcaseBlockEntity). Types it has no book for aren't offered at all.
// - Right-click a shelf with a book: puts it on that shelf (after its books). With an empty hand on a book: takes it.
//   (Items themselves only go in and out through automation, never by hand.)
// - Right-click with a dye (or the Color Palette): dyes it (MowLib's tinting, mixed like leather armour). The first
//   dye swaps the models to grey textures (the "dyed" state), which the colour then tints.
// The model opens to the north at facing=north; the blockstate turns it to face the player who placed it.
public class BookcaseBlock extends Block implements IColorableBlock
{
    public static final EnumProperty<Direction> FACING = HorizontalFacing.FACING;
    public static final BooleanProperty DYED = BooleanProperty.create("dyed");

    // The shelf spaces, in model pixels (facing north): 14 wide (x 1-15) split three ways; two shelves
    private static final float SHELF_LEFT = 1f;
    private static final float SHELF_WIDTH = 14f;

    public BookcaseBlock(Properties properties)
    {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DYED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING, DYED);
    }

    // Open side towards the player; already dyed if the item carries a colour
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context)
    {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite())
                .setValue(DYED, context.getItemInHand().has(DataComponents.DYED_COLOR));
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation)
    {
        return HorizontalFacing.rotate(state, rotation);
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror)
    {
        return HorizontalFacing.mirror(state, mirror);
    }

    // ---- Shelf geometry (also used by the renderer and the Reading Goggles) ----

    // Where the shelf spaces start, front to back, in model pixels (facing north, open side at z 0)
    public float shelfFront(BlockState state)
    {
        return 0f;
    }

    // The floor of each shelf, in model pixels: the top shelf's, then the bottom one's
    public float shelfFloor(int row)
    {
        return row == 0 ? 8.5f : 1f;
    }

    // ---- Books standing on a shelf ----
    // Each shelf's books stand side by side from its left end (as seen from the front), in slot order, each taking as
    // much room as its item model is thick, scaled to BOOK_SCALE. The renderer draws them there, and clicks and the
    // Reading Goggles find them there.

    // Book models scaled to 0.44: 6.2 px tall (shelves are 6.5); three of the thickest (10 px) take 13.2 of the 14 px
    public static final float BOOK_SCALE = 0.44f;
    // Between books, in model pixels
    public static final float BOOK_GAP = 0.15f;
    // Thickness of books whose model doesn't change (Bestiary, Almanac...), in model pixels
    private static final float FIXED_THICKNESS = 5f;
    // A full book's thickness (size_9)
    private static final float MAX_THICKNESS = 10f;
    // How thick the storage books' (fluid, energy, experience) item models are, in model pixels: the renderer stretches
    // them from this to their bookThickness
    public static final float STORAGE_MODEL_THICKNESS = 5f;

    // How thick a book is on a shelf, in model pixels. Item books go by how many of their pages hold something
    // (shelfFullness), so the shelf shows how many more different items each can take; the size follows their item
    // models (mowlib:paged_fullness, one size per tenth: 1.5 px empty, then 2 to 10 px). Storage books (fluid, energy,
    // experience) go the same way by how full their storage is (their one model is stretched to fit: see
    // storageModelStretch). The rest are 5 px, or 10 px for books in #bibliomania:thick_on_shelf.
    public static float bookThickness(ItemStack book)
    {
        if (book.is(BibliomaniaTags.THICK_ON_SHELF)) return MAX_THICKNESS;
        if (book.getItem() instanceof StorageBookItem storage) return thicknessFor(Math.max(0f, storage.shelfFullness(book)));
        if (!(book.getItem() instanceof IPagedStorageItem)) return FIXED_THICKNESS;
        return thicknessFor(shelfFullness(book));
    }

    // One size per tenth full: 1.5 px empty, then 2 to 10 px (the paged books' item model sizes)
    private static float thicknessFor(float fullness)
    {
        int size = Math.clamp((int) Math.floor(fullness * 10 + 1e-4), 0, 9);
        return size == 0 ? 1.5f : size + 1;
    }

    // How much the renderer stretches a book's model along its thickness: storage books have one 5 px model, so it's
    // stretched (or squashed) to their bookThickness; other books' models already have the right size (1)
    public static float storageModelStretch(ItemStack book)
    {
        if (!(book.getItem() instanceof StorageBookItem) || book.is(BibliomaniaTags.THICK_ON_SHELF)) return 1f;
        return bookThickness(book) / STORAGE_MODEL_THICKNESS;
    }

    // The share of an item book's pages that hold something, 0 to 1 (how full it is by kinds of item, not amount)
    public static float shelfFullness(ItemStack book)
    {
        if (!(book.getItem() instanceof IPagedStorageItem paged)) return 0f;
        PagedContents contents = paged.contents(book);
        int used = 0;
        for (int page = 0; page < contents.pages(); page++) if (contents.stack(page).amount() > 0) used++;
        return contents.pages() <= 0 ? 0f : (float) used / contents.pages();
    }

    // What the renderer draws for a book on a shelf: an item book's item model picks its size by amount
    // (mowlib:paged_fullness), so it's drawn from a copy whose amount matches its pages used: that many full pages
    // (of stone; only the size shows). Anything else as it is.
    public static ItemStack shelfLook(ItemStack book)
    {
        if (!(book.getItem() instanceof IPagedStorageItem paged)) return book;
        PagedContents contents = paged.contents(book);
        int used = Math.round(shelfFullness(book) * contents.pages());
        int capacity = Math.max(1, paged.pageCapacity(book));
        List<ResourceStack<ItemResource>> pages = new ArrayList<>();
        for (int page = 0; page < used; page++) pages.add(new ResourceStack<>(ItemResource.of(Items.STONE), capacity));
        ItemStack look = book.copy();
        look.set(MowLibDataComponents.PAGED_CONTENTS.get(), new PagedContents(contents.pages(), contents.page(), pages));
        return look;
    }

    // The room a book takes on the shelf (with its gap), in model pixels
    public static float bookWidth(ItemStack book)
    {
        return book.isEmpty() ? 0f : bookThickness(book) * BOOK_SCALE + BOOK_GAP;
    }

    // Which slot (0-5) a click or the crosshair is on, or -1. Only the open side counts. On a book: that book's slot;
    // in the empty space after a shelf's books: the first empty slot on that shelf (where a book put there goes).
    public int slotAt(BlockState state, BlockHitResult hit, BookcaseBlockEntity shelf)
    {
        Direction facing = state.getValue(FACING);
        if (hit.getDirection() != facing) return -1;
        BlockPos pos = hit.getBlockPos();
        Vec3 at = hit.getLocation().subtract(pos.getX(), pos.getY(), pos.getZ());
        // Across the model (its x, 0-1) whichever way it's turned: the blockstate turns the model's east side to
        // face south at facing=east, west at facing=south, north at facing=west
        double modelX = switch (facing)
        {
            case EAST -> at.z();
            case SOUTH -> 1.0 - at.x();
            case WEST -> 1.0 - at.z();
            default -> at.x();
        };
        // From the shelf's left end as seen from the front (the model's x 15), in pixels
        double fromLeft = SHELF_LEFT + SHELF_WIDTH - modelX * 16.0;
        if (fromLeft < 0 || fromLeft >= SHELF_WIDTH) return -1;
        int first = at.y() >= 0.5 ? 0 : 3;
        float cursor = 0f;
        for (int slot = first; slot < first + 3; slot++)
        {
            ItemStack book = shelf.getBook(slot);
            if (book.isEmpty()) continue;
            cursor += bookWidth(book);
            if (fromLeft < cursor) return slot;
        }
        for (int slot = first; slot < first + 3; slot++)
        {
            if (shelf.getBook(slot).isEmpty()) return slot;
        }
        return -1;
    }

    // Any Bibliomania book (its block is a BookBlock) can stand on a shelf
    public static boolean isShelfBook(ItemStack stack)
    {
        // The books, and the Atlas (it stands on a shelf like a book, but holds no storage)
        return stack.getItem() instanceof BlockItem item && item.getBlock() instanceof BookBlock || stack.getItem() instanceof AtlasItem;
    }

    // ---- Block entity ----

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new BookcaseBlockEntity(pos, state);
    }

    // The colours are kept in BookcaseBlockEntity, not MowLib's plain tint block entity
    @Override
    public boolean usesTintBlockEntity()
    {
        return false;
    }

    // Server ticks: the books' own ticking, and syncing (see MobBookBlock#getTicker for how this works)
    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    {
        if (level.isClientSide() || type != libBlockEntityRegistry.BOOKCASE.get()) return null;
        return (tickLevel, pos, tickState, blockEntity) -> ((BookcaseBlockEntity) blockEntity).serverTick((ServerLevel) tickLevel);
    }

    // ---- Right-click ----

    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        // A dye: tint it, and swap to the grey textures the first time
        // Dyeing is a setting: not while locked (Librarian's Seal)
        boolean locked = level.getBlockEntity(pos) instanceof LibraryLockable lockable && lockable.isLocked();
        InteractionResult dyed = locked ? InteractionResult.TRY_WITH_EMPTY_HAND : tryDyeBlock(stack, state, level, pos, player, hitResult);
        if (dyed == InteractionResult.SUCCESS)
        {
            if (!level.isClientSide() && !state.getValue(DYED)) level.setBlock(pos, state.setValue(DYED, true), Block.UPDATE_ALL);
            return dyed;
        }
        if (!isShelfBook(stack) || !(level.getBlockEntity(pos) instanceof BookcaseBlockEntity shelf)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        int slot = slotAt(state, hitResult, shelf);
        if (slot < 0) return InteractionResult.TRY_WITH_EMPTY_HAND;
        // On a book: swap them (the held book goes on the shelf, the shelf's book into the hand, or the inventory when
        // more books are held). Passing on with TRY_WITH_EMPTY_HAND here would run useWithoutItem, which takes the
        // shelf's book into the hand and so replaced (deleted) the held one.
        if (!level.isClientSide())
        {
            ItemStack taken = shelf.getBook(slot).copy();
            shelf.setBook(slot, stack.copyWithCount(1));
            stack.consume(1, player);
            if (!taken.isEmpty())
            {
                if (player.getItemInHand(hand).isEmpty()) player.setItemInHand(hand, taken);
                else StorageInteractions.giveToPlayer(player, taken);
            }
            level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_INSERT, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    // Empty hand: take the book from the shelf space looked at
    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof BookcaseBlockEntity shelf)) return InteractionResult.PASS;
        int slot = slotAt(state, hitResult, shelf);
        if (slot < 0 || shelf.getBook(slot).isEmpty())
        {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide())
        {
            ItemStack book = shelf.getBook(slot).copy();
            shelf.setBook(slot, ItemStack.EMPTY);
            // This also runs when the hand holds something that isn't a book (useItemOn passes it on): then the book
            // goes to the inventory instead of replacing what's held
            if (player.getMainHandItem().isEmpty()) player.setItemInHand(InteractionHand.MAIN_HAND, book);
            else StorageInteractions.giveToPlayer(player, book);
            level.playSound(null, pos, SoundEvents.CHISELED_BOOKSHELF_PICKUP, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    // ---- Comparators: how full its storage books are ----

    @Override
    protected boolean hasAnalogOutputSignal(BlockState state)
    {
        return true;
    }

    @Override
    protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos, Direction direction)
    {
        if (!(level.getBlockEntity(pos) instanceof BookcaseBlockEntity shelf)) return 0;
        float fullness = shelf.fullness();
        return fullness < 0 ? 0 : (int) Math.ceil(fullness * 15);
    }
}
