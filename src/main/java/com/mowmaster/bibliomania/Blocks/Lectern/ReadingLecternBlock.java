package com.mowmaster.bibliomania.Blocks.Lectern;

import com.mowmaster.mowlib.block.HorizontalFacing;
import com.mowmaster.bibliomania.Blocks.Library.LibraryCosts;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.network.chat.Component;
import com.mowmaster.mowlib.items.tools.FilterToolItem;
import java.util.Map;
import java.util.List;
import java.util.EnumMap;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.paging.IPageable;
import com.mowmaster.mowlib.paging.PageArrows;
import com.mowmaster.mowlib.tint.IColorableBlock;
import com.mowmaster.mowlib.util.CBPixelBox;
import com.mowmaster.mowlib.workcard.IWorkCard;
import com.mowmaster.mowlib.workcard.WorkCardType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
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
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import com.mowmaster.mowlib.storage.StorageInteractions;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

// The Reading Lectern: the player's way into the Bookcases a MowLib work card (area or locations) points at.
// - Right-click with an area or locations card in the offhand: puts it in (swapping out any card it had). Sneak +
//   right-click with an empty hand: takes the card out.
// - Arrows on the top (or MowLib's page keys while looking at it): turn through every page of every book in the
//   linked cases (ReadingLecternBlockEntity). Sneak + an arrow turns the open book's own pages (a Ledger's trades).
// - A whole book with pages of its own open (a Ledger: its trades): the arrows drawn on that book turn the book's
//   pages, the lectern's own arrows (at the desk's front corners) turn the lectern's. The book's arrows work while
//   sealed too: choosing a trade isn't a setting.
// - Right-click with anything else: on a page of items it's stored in the linked cases' item books; with a whole book
//   open the lectern is that book (LecternActions), and only the book's own action happens (nothing if it can't use
//   the item, which stays in the hand). An empty hand on a whole book too (a Book of Experience stores your levels).
// - Left-click (LecternEvents): takes one of the open page's item (sneak: a stack), or harvests an open Almanac.
// - Dyes tint it, like the Bookcase (the first dye swaps to grey textures).
// Its shape, arrows and where the open page is drawn are asked per state (shape, pageArrows, bookArrows, desk), so the
// Half Reading Lectern (HalfReadingLecternBlock: a smaller desk in half the block) can give its own.
public class ReadingLecternBlock extends Block implements IColorableBlock
{
    public static final EnumProperty<Direction> FACING = HorizontalFacing.FACING;
    public static final BooleanProperty DYED = BooleanProperty.create("dyed");
    // Sealed (Librarian's Seal): it stays on its page, card catalogs don't move it, and the model has no arrows
    public static final BooleanProperty LOCKED = BooleanProperty.create("locked");

    // Base, post, and the slanted top as three steps rising away from the reader (facing north: low at the north), so
    // a click on the top lands about where the model's surface is. One shape for every facing: the steps are turned
    // to match in SHAPES.
    // Where the slanted desk starts (9 px up): clicks below it are on the pillar or base
    private static final double DESK_BOTTOM = 9.0 / 16.0;

    private static final List<CBPixelBox> BOXES = List.of(
            new CBPixelBox(3, 0, 3, 13, 2, 13),
            new CBPixelBox(5, 2, 5, 11, 11, 11),
            new CBPixelBox(1, 9, 1, 15, 10.5, 5),
            new CBPixelBox(1, 9, 5, 15, 12, 9),
            new CBPixelBox(1, 9, 9, 15, 13.7, 13));
    private static final Map<Direction, VoxelShape> SHAPES = new EnumMap<Direction, VoxelShape>(Direction.class);
    static
    {
        for (Direction facing : Direction.Plane.HORIZONTAL)
        {
            int turns = HorizontalFacing.quarterTurns(facing);
            SHAPES.put(facing, CBPixelBox.union(BOXES.stream().map(box -> box.rotateY(turns)).toList()));
        }
    }

    // The model's arrows sit at the low (reader's) end of the slanted top, near its corners (facing north): click
    // boxes over the lowest step's top, a little bigger so they're easy to hit. The reader stands at the north, so a
    // top face's texture is upside down to them: the arrow texture drawn at the west (their right) points right, and
    // is the forward arrow; the east one (their left) points left, back. (Until now these two were the other way
    // round, so the arrow pointing right turned back.)
    private static final PageArrows ARROWS = new PageArrows(
            new CBPixelBox(10.5, 0, 0.5, 14.5, 16, 5.5),
            new CBPixelBox(1.5, 0, 0.5, 5.5, 16, 5.5),
            true);

    // The open book's own arrows, where the book drawn on the desk has them (ClientSide/ReadingLecternRenderer: the
    // book turned half round and shrunk to 0.6 round the middle, so its far-corner arrows (PageArrows.BOOK_CORNERS)
    // land in front of the middle, at about x 3-5 and 11-13, z 4-6, as modelled facing north). Its back arrow ends up
    // on the east (the reader's left, as on a placed book), half a pixel bigger each way. Checked before the
    // lectern's own arrows, which they overlap.
    private static final PageArrows BOOK_ARROWS = new PageArrows(
            new CBPixelBox(10.8, 0, 3.6, 13.6, 16, 6.4),
            new CBPixelBox(2.4, 0, 3.6, 5.2, 16, 6.4),
            true);

    // Where the open page is drawn on the desk (ClientSide/ReadingLecternRenderer), in pixels as modelled facing north:
    // the open book's bottom middle (bookZ from the block's middle, + towards the back, away from the reader; bookY up)
    // and the size it's drawn at, and where the item of a page of items sits. screen: the book stands upright facing
    // the reader and the item lies flat on the board like a framed item (the Half Reading Lectern), rather than the
    // book lying on the slanted top and the item spinning over it. A record: a small class that's just these values
    // (with a constructor, getters named after them, equals and toString made for it).
    public record Desk(float bookZ, float bookY, float bookScale, float itemZ, float itemY, boolean screen) {}

    // The book just over the middle of the top, at 0.6; the item a little towards the reader (2.1 px)
    public static final Desk FULL_DESK = new Desk(0f, 13f, 0.6f, -2.1f, 13.6f, false);

    public ReadingLecternBlock(Properties properties)
    {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(DYED, false).setValue(LOCKED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        builder.add(FACING, DYED, LOCKED);
    }

    // The low edge (the reader's side) towards the player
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

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context)
    {
        return shape(state);
    }

    // ---- What the half lectern changes ----

    protected VoxelShape shape(BlockState state)
    {
        return SHAPES.get(state.getValue(FACING));
    }

    // The lectern's own page arrows (at the desk's low corners)
    protected PageArrows pageArrows(BlockState state)
    {
        return ARROWS;
    }

    // The open book's own arrows (where the book drawn on the desk has them)
    protected PageArrows bookArrows(BlockState state)
    {
        return BOOK_ARROWS;
    }

    public Desk desk(BlockState state)
    {
        return FULL_DESK;
    }

    // Whether a click is on the desk (the open book's, when a whole book is open) rather than the stand, where
    // whatever's held is always stored: the slanted top, above the pillar
    protected boolean onDesk(BlockState state, BlockPos pos, BlockHitResult hit)
    {
        return hit.getLocation().y - pos.getY() >= DESK_BOTTOM;
    }

    // Which arrow a click is on: -1 back, +1 forward, 0 neither (LecternEvents asks, to let sneak-clicks through)
    public static int arrowAt(BlockState state, BlockHitResult hit)
    {
        return state.getBlock() instanceof ReadingLecternBlock lectern ? lectern.pageArrows(state).arrowAt(state.getValue(FACING), hit) : 0;
    }

    // ---- Block entity ----

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new ReadingLecternBlockEntity(pos, state);
    }

    @Override
    public boolean usesTintBlockEntity()
    {
        return false;
    }

    @Override
    public <T extends BlockEntity> @Nullable BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type)
    {
        if (level.isClientSide() || type != libBlockEntityRegistry.READING_LECTERN.get()) return null;
        return (tickLevel, pos, tickState, blockEntity) -> ((ReadingLecternBlockEntity) blockEntity).serverTick((ServerLevel) tickLevel);
    }

    // ---- Redstone: a pulse crafts once with a Crafting Book open (into the library) ----

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighborBlock, @Nullable Orientation orientation, boolean movedByPiston)
    {
        super.neighborChanged(state, level, pos, neighborBlock, orientation, movedByPiston);
        if (!(level instanceof ServerLevel serverLevel) || !(level.getBlockEntity(pos) instanceof ReadingLecternBlockEntity lectern)) return;
        // hasNeighborSignal: any redstone power reaching the block from any side
        if (lectern.signalRose(level.hasNeighborSignal(pos))) LecternActions.redstoneCraft(serverLevel, lectern);
    }

    // ---- Right-click ----

    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof ReadingLecternBlockEntity lectern)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        // A library out of knowledge (LibraryCosts): its lecterns can't be used
        if (LibraryCosts.blocked(level, lectern, pos, player)) return InteractionResult.SUCCESS;
        if (turnPage(state, level, pos, player, lectern, hitResult)) return InteractionResult.SUCCESS;

        // MowLib's Filter Tool: card catalog items matched fuzzy (at any damage) or exact. A setting: not while sealed.
        if (stack.getItem() instanceof FilterToolItem)
        {
            if (!level.isClientSide())
            {
                if (lectern.isLocked()) player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".library.locked"));
                else
                {
                    boolean exact = lectern.toggleExact();
                    player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".requestor." + (exact ? "match_exact" : "match_fuzzy")));
                    level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.6f, exact ? 0.55f : 0.5f);
                }
            }
            return InteractionResult.SUCCESS;
        }

        // Dyeing is a setting: not while locked (Librarian's Seal). With a whole book open the dye is the book's (a
        // Bestiary's sheep); sneak to dye the lectern then (LecternEvents lets that click through). showsWholeBook is
        // synced, so both sides agree.
        boolean bookTakesDye = lectern.showsWholeBook() && !player.isShiftKeyDown();
        InteractionResult dyed = lectern.isLocked() || bookTakesDye ? InteractionResult.TRY_WITH_EMPTY_HAND : tryDyeBlock(stack, state, level, pos, player, hitResult);
        if (dyed == InteractionResult.SUCCESS)
        {
            if (!level.isClientSide() && !state.getValue(DYED)) level.setBlock(pos, state.setValue(DYED, true), Block.UPDATE_ALL);
            return dyed;
        }

        if (insertCard(level, pos, player, lectern)) return InteractionResult.SUCCESS;

        // A whole book open: only the book uses it (if it can't, nothing happens and the item stays in the hand).
        // A page of items: it's stored. The client can't tell for sure (it doesn't know the cases), so it always says
        // SUCCESS and the server decides.
        if (level instanceof ServerLevel serverLevel)
        {
            // The pillar and base (below the desk; the screen's sill) always store what's held, whatever's open on top
            boolean onDesk = onDesk(state, pos, hitResult);
            if (onDesk && lectern.typeSelection() != null) LecternActions.useType(serverLevel, player, hand, stack, lectern);
            else if (onDesk && lectern.isBookOpen(serverLevel)) LecternActions.use(serverLevel, player, hand, stack, lectern);
            else if (lectern.store(stack) > 0) level.playSound(null, pos, SoundEvents.BUNDLE_INSERT, SoundSource.BLOCKS, 0.8f, 1f);
            else level.playSound(null, pos, SoundEvents.BUNDLE_INSERT_FAIL, SoundSource.BLOCKS, 0.8f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    // Empty hand: the arrows, or sneak to take the card out
    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof ReadingLecternBlockEntity lectern)) return InteractionResult.PASS;
        if (LibraryCosts.blocked(level, lectern, pos, player)) return InteractionResult.SUCCESS;
        if (turnPage(state, level, pos, player, lectern, hitResult)) return InteractionResult.SUCCESS;
        if (insertCard(level, pos, player, lectern)) return InteractionResult.SUCCESS;
        // A whole book open: an empty hand on it (a Book of Experience gives its levels...)
        // A library-wide type drawer open: an empty hand on it (experience is stored...)
        if (!player.isShiftKeyDown() && lectern.showsType())
        {
            if (level instanceof ServerLevel serverLevel) LecternActions.useType(serverLevel, player, InteractionHand.MAIN_HAND, ItemStack.EMPTY, lectern);
            return InteractionResult.SUCCESS;
        }
        if (!player.isShiftKeyDown() && lectern.showsWholeBook() && !lectern.getShownBook().isEmpty())
        {
            if (level instanceof ServerLevel serverLevel) LecternActions.use(serverLevel, player, InteractionHand.MAIN_HAND, ItemStack.EMPTY, lectern);
            return InteractionResult.SUCCESS;
        }
        // A page of items (or a card catalog item): an empty hand says what it is and how many the library holds, for
        // players without Reading Glasses
        if (!player.isShiftKeyDown() && !lectern.getShown().isEmpty())
        {
            if (level instanceof ServerLevel serverLevel) LecternActions.tellStock(serverLevel, player, lectern);
            return InteractionResult.SUCCESS;
        }
        if (!player.isShiftKeyDown() || !lectern.hasCard() || lectern.isLocked()) return InteractionResult.PASS;
        if (!level.isClientSide())
        {
            StorageInteractions.giveToPlayer(player, lectern.swapCard(ItemStack.EMPTY));
            level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 1f);
        }
        return InteractionResult.SUCCESS;
    }

    // A book whose own pages can turn (a Ledger with more than one trade)
    private static boolean hasOwnPages(ItemStack book)
    {
        // Mass Books have no arrows drawn (sneak + the page keys still pick a variant)
        if (book.getItem() instanceof com.mowmaster.bibliomania.Blocks.MassBook.MassBookItem) return false;
        return book.getItem() instanceof IPageable pageable && pageable.getPageCount(book) > 1;
    }

    // An area or locations card in the offhand: in it goes (whatever the main hand holds), and any card the lectern had
    // comes back. Checked first on every right-click, so the main hand's item isn't stored instead.
    private static boolean insertCard(Level level, BlockPos pos, Player player, ReadingLecternBlockEntity lectern)
    {
        ItemStack offhand = player.getOffhandItem();
        if (!(offhand.getItem() instanceof IWorkCard card) || !WorkCardType.AREA_OR_LOCATIONS.accepts(card.getWorkCardType())) return false;
        // The card is a setting: not while locked (the click is still used, so the card isn't stored instead)
        if (lectern.isLocked()) return true;
        if (!level.isClientSide())
        {
            ItemStack old = lectern.swapCard(offhand.copyWithCount(1));
            offhand.consume(1, player);
            if (!old.isEmpty()) StorageInteractions.giveToPlayer(player, old);
            level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 1f);
        }
        return true;
    }

    // An arrow: the open book's own (on the book drawn on the desk), else the lectern's pages, or with sneak the open
    // book's own pages (a Ledger's trades)
    private boolean turnPage(BlockState state, Level level, BlockPos pos, Player player, ReadingLecternBlockEntity lectern, BlockHitResult hitResult)
    {
        // The book's arrows: only when a whole book with pages of its own is open (showsWholeBook and the shown book
        // are synced, so both sides agree). Sealed or not.
        if (lectern.showsWholeBook() && hasOwnPages(lectern.getShownBook()))
        {
            int bookTurn = bookArrows(state).arrowAt(state.getValue(FACING), hitResult);
            if (bookTurn != 0)
            {
                if (level instanceof ServerLevel serverLevel && LecternActions.turnBookPage(serverLevel, bookTurn, lectern))
                {
                    PageArrows.playTurnSound(level, pos);
                }
                return true;
            }
        }
        // Sealed: no arrows (and the pages don't turn)
        if (state.getValue(LOCKED)) return false;
        int turn = pageArrows(state).arrowAt(state.getValue(FACING), hitResult);
        if (turn == 0) return false;
        if (level instanceof ServerLevel serverLevel)
        {
            if (!player.isShiftKeyDown() || !LecternActions.turnBookPage(serverLevel, turn, lectern)) lectern.turnPage(turn);
            PageArrows.playTurnSound(level, pos);
        }
        return true;
    }
}
