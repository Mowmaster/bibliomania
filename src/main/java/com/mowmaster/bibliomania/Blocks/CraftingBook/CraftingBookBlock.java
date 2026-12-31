package com.mowmaster.bibliomania.Blocks.CraftingBook;

import com.mowmaster.mowlib.items.filters.TagGetterItem;
import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.Book.PickupableBook;
import com.mowmaster.mowlib.block.HorizontalFacing;
import com.mowmaster.mowlib.paging.PageArrows;
import com.mowmaster.mowlib.storage.StorageInteractions;
import com.mowmaster.mowlib.util.CBPixelBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jetbrains.annotations.NotNull;

// The Crafting Book placed: a 3x3 grid on the left page, what it makes on the right. Every cell shows, so there are no
// page arrows: the page keys still move the selected cell.
// - right-click a grid cell with an item: one goes into that cell (sneaking: the held stack); anywhere else on the
//   book: into the selected cell
// - right-click a cell with MowLib's Tag Getter: the cell stands for its selected item tag (what it held comes back);
//   with no tag selected, a tag cell goes back to an empty one. A tag cell shows the tag's first item with a Tag Getter
//   in its corner; only a library (lectern, Storage Crafter) can supply it.
// - when more than one recipe matches the grid, the result slot is gold and arrows under it pick another (right-click)
// - left-click a grid cell: takes 1 out (sneak: all of it); a tag cell goes back to an empty one
// - left-click the right page: crafts once (sneaking: up to a stack of the result), using the book's items (never the last of a stackable item); the result and
//   anything the recipe leaves (empty buckets...) go to the player
// - sneak + right-click with an empty hand: picks it up, contents and all
public class CraftingBookBlock extends BookBlock
{
    public static final int OUTPUT = 9;

    // In the north-facing model's pixels: the grid's cells on the left page (columns left to right, rows away from the
    // reader first), the result on the right page. CraftingBookRenderer draws them at the same places.
    public static final float[] CELL_X = {0f, 2.5f, 5f, 7.5f};
    public static final float[] CELL_Z = {2f, 5f, 8f, 11f};
    public static final CBPixelBox OUTPUT_BOX = new CBPixelBox(8.5, 0, 2, 16, 16, 11);
    // Under the result on the right page: the arrows to the previous and next of the recipes the grid matches (only
    // drawn, and only clicked, while more than one does)
    public static final CBPixelBox RECIPE_BACK = new CBPixelBox(9, 0, 11.75, 11.75, 16, 14.5);
    public static final CBPixelBox RECIPE_FORWARD = new CBPixelBox(12.75, 0, 11.75, 15.5, 16, 14.5);
    // The top of the pages for each THICKNESS (from the models), where the items lie
    public static final float[] PAGE_TOP = {0.85f, 1.35f, 1.85f, 2.85f, 3.85f, 4.85f};

    public CraftingBookBlock(Properties properties)
    {
        // BookBlock's page settings aren't used
        super(properties, 1, 1);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state)
    {
        return new CraftingBookBlockEntity(pos, state);
    }

    // BookBlock's paged storage isn't used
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

    // Which part of the book a hit is on: a cell 0-8, OUTPUT, or -1 (the cover, the arrows...). Top face only.
    public static int partAt(BlockState state, BlockHitResult hit)
    {
        if (hit.getDirection() != Direction.UP) return -1;
        Vec3 pixel = CBPixelBox.pixelInside(hit);
        int turns = HorizontalFacing.quarterTurns(state.getValue(FACING));
        if (OUTPUT_BOX.rotateY(turns).contains(pixel)) return OUTPUT;
        for (int row = 0; row < 3; row++)
        {
            for (int column = 0; column < 3; column++)
            {
                CBPixelBox cell = new CBPixelBox(CELL_X[column], 0, CELL_Z[row], CELL_X[column + 1], 16, CELL_Z[row + 1]);
                if (cell.rotateY(turns).contains(pixel)) return row * 3 + column;
            }
        }
        return -1;
    }

    // -1 / +1 on a recipe arrow (top face only), 0 anywhere else
    public static int recipeArrowAt(BlockState state, BlockHitResult hit)
    {
        if (hit.getDirection() != Direction.UP) return 0;
        Vec3 pixel = CBPixelBox.pixelInside(hit);
        int turns = HorizontalFacing.quarterTurns(state.getValue(FACING));
        if (RECIPE_BACK.rotateY(turns).contains(pixel)) return -1;
        if (RECIPE_FORWARD.rotateY(turns).contains(pixel)) return 1;
        return 0;
    }

    // ---- Right-click: recipe arrows, put in ----

    // A click on a recipe arrow while there's a choice: the previous or next recipe (whatever's in the hand). The
    // contents (and so the choice) are synced, so both sides agree.
    private static boolean pickRecipe(Level level, BlockPos pos, BlockState state, CraftingBookBlockEntity book, BlockHitResult hit)
    {
        if (!book.contents().hasRecipeChoice()) return false;
        int step = recipeArrowAt(state, hit);
        if (step == 0) return false;
        if (level instanceof ServerLevel serverLevel)
        {
            book.setContents(CraftingBookCrafting.cycleRecipe(serverLevel, book.contents(), step));
            PageArrows.playTurnSound(level, pos);
        }
        return true;
    }

    @Override
    protected @NotNull InteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
                                                   Player player, InteractionHand hand, BlockHitResult hitResult)
    {
        if (!(level.getBlockEntity(pos) instanceof CraftingBookBlockEntity book)) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (pickRecipe(level, pos, state, book, hitResult)) return InteractionResult.SUCCESS;
        if (stack.isEmpty()) return InteractionResult.TRY_WITH_EMPTY_HAND;
        if (level instanceof ServerLevel)
        {
            int part = partAt(state, hitResult);
            int slot = part >= 0 && part < OUTPUT ? part : book.contents().selected();
            // MowLib's Tag Getter: the cell stands for its selected tag; what the cell held comes back
            if (stack.getItem() instanceof TagGetterItem)
            {
                CraftingContents tagged = CraftingBookItem.withTagFrom(book.contents(), slot, stack);
                if (tagged == null)
                {
                    level.playSound(null, pos, SoundEvents.BUNDLE_INSERT_FAIL, SoundSource.BLOCKS, 0.8f, 1f);
                    return InteractionResult.SUCCESS;
                }
                ItemStack held = book.extract(slot, Integer.MAX_VALUE);
                if (!held.isEmpty()) StorageInteractions.giveToPlayer(player, held);
                book.setContents(CraftingBookItem.withTagFrom(book.contents(), slot, stack));
                player.sendOverlayMessage(CraftingBookItem.slotLine(book.contents(), slot));
                level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 1.2f);
                return InteractionResult.SUCCESS;
            }
            // One at a time (setting out a recipe: a chest's eight planks), or sneaking the whole held stack
            // (CraftingBookEvents lets a sneaking click with an item reach the book)
            int inserted = book.insert(slot, stack, player.isShiftKeyDown() ? stack.getCount() : 1);
            if (inserted > 0)
            {
                stack.consume(inserted, player); // creative players keep their stack
                level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 1f);
            }
        }
        return InteractionResult.SUCCESS;
    }

    // Empty hand: a recipe arrow, or sneak to pick it up
    @Override
    protected @NotNull InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult)
    {
        if (level.getBlockEntity(pos) instanceof CraftingBookBlockEntity book && pickRecipe(level, pos, state, book, hitResult)) return InteractionResult.SUCCESS;
        if (!player.isShiftKeyDown()) return InteractionResult.PASS;
        if (level instanceof ServerLevel serverLevel) PickupableBook.pickUp(serverLevel, pos, player);
        return InteractionResult.SUCCESS;
    }

    // ---- Left-click: take out or craft (survival attack; creative breaks instantly, so onDestroyedByPlayer) ----

    @Override
    protected void attack(BlockState state, Level level, BlockPos pos, Player player)
    {
        if (level instanceof ServerLevel serverLevel) leftClick(serverLevel, state, pos, player);
    }

    @Override
    public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player, ItemStack toolStack,
                                       boolean willHarvest, FluidState fluid)
    {
        if (player.isCreative() && level instanceof ServerLevel serverLevel) leftClick(serverLevel, state, pos, player);
        return false;
    }

    private void leftClick(ServerLevel level, BlockState state, BlockPos pos, Player player)
    {
        if (!(level.getBlockEntity(pos) instanceof CraftingBookBlockEntity book)) return;
        // attack() isn't told where the block was hit: work it out from where the player is looking
        // (pick: blocks only, false = not fluids)
        if (!(player.pick(player.blockInteractionRange(), 1f, false) instanceof BlockHitResult hit) || !hit.getBlockPos().equals(pos)) return;
        int part = partAt(state, hit);
        if (part < 0) return;
        if (part == OUTPUT)
        {
            // Sneaking: up to a stack of the result; otherwise once
            int aim = player.isShiftKeyDown() ? CraftingBookCrafting.stackOf(book.contents()) : 1;
            CraftingBookCrafting.CraftedMany crafted = CraftingBookCrafting.craftUpTo(level, book.contents(), null, pos, aim);
            if (crafted.times() <= 0)
            {
                level.playSound(null, pos, SoundEvents.BUNDLE_INSERT_FAIL, SoundSource.BLOCKS, 0.8f, 1f);
                return;
            }
            book.setContents(crafted.contents());
            for (ItemStack result : crafted.results()) StorageInteractions.giveToPlayer(player, result);
            for (ItemStack leftover : crafted.leftovers()) StorageInteractions.giveToPlayer(player, leftover);
            level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.8f);
            return;
        }
        // A tag cell: back to an empty one
        if (book.contents().isTag(part))
        {
            book.setContents(book.contents().withTag(part, null));
            level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 0.8f);
            return;
        }
        ItemStack taken = book.extract(part, player.isShiftKeyDown() ? 64 : 1);
        if (taken.isEmpty()) return;
        StorageInteractions.giveToPlayer(player, taken);
        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.3f, 1f);
    }
}
