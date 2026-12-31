package com.mowmaster.bibliomania.Blocks.Lectern;

import com.mowmaster.mowlib.items.filters.TagGetterItem;
import com.mowmaster.bibliomania.Blocks.Book.BookSounds;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.network.chat.Component;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookCrafting;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookItem;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingContents;
import com.mowmaster.mowlib.transport.TransportType;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookBehaviours;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookBehaviour;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import net.minecraft.world.Containers;
import net.neoforged.neoforge.transfer.item.ItemResource;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.bibliomania.Blocks.BarterBook.BarterBookItem;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.CropBook.CropBookActions;
import com.mowmaster.bibliomania.Blocks.CropBook.CropBookItem;
import com.mowmaster.bibliomania.Blocks.CropBook.CropContents;
import com.mowmaster.bibliomania.Blocks.CropBook.CropProfile;
import com.mowmaster.bibliomania.Blocks.EssenceBook.EssenceBookItem;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookItem;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookBlock;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookItem;
import com.mowmaster.bibliomania.Blocks.VillagerBook.VillagerBookActions;
import com.mowmaster.bibliomania.Blocks.VillagerBook.VillagerBookItem;
import com.mowmaster.bibliomania.Blocks.VillagerBook.VillagerContents;
import com.mowmaster.mowlib.paging.IPageable;
import com.mowmaster.mowlib.registry.MowLibDataComponents;
import com.mowmaster.mowlib.storage.StorageInteractions;
import com.mowmaster.mowlib.transport.TransportContents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

// The Reading Lectern standing in for the whole book on its open page: clicks on the lectern do what that book does,
// to the book on its shelf. Each book's own code does the work:
// - Farmer's Almanac: soil, seeds, boosts and yield items, bone meal, water buckets; left-click harvests with the held
//   tool (trees: axe or shears)
// - Trader's Ledger: a price trades, an upgrade upgrades; sneak + the arrows or page keys picks the trade
// - Book of Barter: gold for the piglin (and upgrades): it barters from that gold, the goods going into the cases
// - Bestiary and Book of Essence: their inventory clicks: breeding food, dyes, boosts, milking containers, shears,
//   swords (left-click with a sword kills too)
// - Books of Fluids, Experience and Energy: their placed-book actions (buckets, bottles, tanks, batteries; an empty
//   hand stores your experience, left-click takes it back), run on a block entity copy of the book (see placed)
// Everything runs on the server; true if the click did something. Changes go back to the bookcase
// (BookcaseBlockEntity#bookUpdated) and the lectern re-reads its page.
public final class LecternActions
{
    private LecternActions() {}

    // Right-click on the lectern with `held` (EMPTY: an empty hand)
    public static boolean use(ServerLevel level, Player player, InteractionHand hand, ItemStack held, ReadingLecternBlockEntity lectern)
    {
        ReadingLecternBlockEntity.Page page = lectern.currentPage();
        if (page == null || page.bookPage() >= 0) return false;
        BookcaseBlockEntity shelf = page.shelf();
        ItemStack book = shelf.getBook(page.slot());
        BlockPos pos = lectern.getBlockPos();
        boolean used = false;
        // Wool under the lectern: the book's kills, shearing, milking and harvests make no sound (BookSounds)
        boolean quiet = BookSounds.woolUnder(level, pos);
        if (book.getItem() instanceof CropBookItem) used = BookSounds.quietly(quiet, () -> useCrop(level, player, hand, held, book, pos));
        else if (book.getItem() instanceof VillagerBookItem) used = useLedger(level, player, held, book, pos);
        else if (book.getItem() instanceof BarterBookItem) used = BarterBookItem.lecternUse(book, held, player);
        else if (book.getItem() instanceof MobBookItem) used = BookSounds.quietly(quiet, () -> MobBookItem.lecternUse(book, held, player));
        else if (book.getItem() instanceof EssenceBookItem) used = BookSounds.quietly(quiet, () -> EssenceBookItem.lecternUse(book, held, player));
        else if (book.getItem() instanceof CraftingBookItem) used = useCrafting(level, player, held, book);
        else if (book.getItem() instanceof StorageBookItem storage)
        {
            // An empty hand counts unless the book passes; an item when the book used it (not "try with empty hand")
            used = placed(level, book, pos, copy -> held.isEmpty()
                    ? storage.book().behaviour().useWithoutItemPlaced(copy, level, pos, player) != InteractionResult.PASS
                    : storage.book().behaviour().useItemOnPlaced(held, copy, level, pos, player, hand).consumesAction());
        }
        if (used) done(level, shelf, page.slot(), lectern);
        return used;
    }

    // Left-click on the lectern
    public static boolean attack(ServerLevel level, Player player, ReadingLecternBlockEntity lectern)
    {
        ReadingLecternBlockEntity.Page page = lectern.currentPage();
        if (page == null || page.bookPage() >= 0) return false;
        BookcaseBlockEntity shelf = page.shelf();
        ItemStack book = shelf.getBook(page.slot());
        ItemStack held = player.getMainHandItem();
        BlockPos pos = lectern.getBlockPos();
        boolean used = false;
        // Wool under the lectern: the book's kills, shearing, milking and harvests make no sound (BookSounds)
        boolean quiet = BookSounds.woolUnder(level, pos);
        if (book.getItem() instanceof CropBookItem) used = BookSounds.quietly(quiet, () -> harvestCrop(level, player, book, pos));
        // A sword's kill (and shears, milking) are the books' right-click actions in an inventory
        else if (book.getItem() instanceof MobBookItem) used = BookSounds.quietly(quiet, () -> MobBookItem.lecternUse(book, held, player));
        else if (book.getItem() instanceof EssenceBookItem) used = BookSounds.quietly(quiet, () -> EssenceBookItem.lecternUse(book, held, player));
        // A Crafting Book crafts once; the result goes to the player
        else if (book.getItem() instanceof CraftingBookItem) used = craft(level, lectern, book, player);
        else if (book.getItem() instanceof StorageBookItem storage)
        {
            used = placed(level, book, pos, copy -> storage.book().behaviour().leftClickPlaced(copy, level, pos, player));
        }
        if (used) done(level, shelf, page.slot(), lectern);
        return used;
    }

    // ---- A library-wide type drawer (Fluids, Experience, Energy) ----
    // The click goes to the library's books of the type one by one, each through its own placed-book action on a copy
    // (placed, as for a single open book), best first (books holding the drawer's fluid, then empty ones): the first
    // book it changes ends it. An empty hand (storing experience) goes on to every book, each taking what it can.

    public static boolean useType(ServerLevel level, Player player, InteractionHand hand, ItemStack held, ReadingLecternBlockEntity lectern)
    {
        DrawerEntry entry = lectern.typeSelection();
        LibraryControllerBlockEntity library = lectern.library(level, lectern.getBlockPos());
        TransportType<?> type = entry == null ? null : entry.transportType();
        if (type == null || library == null) return false;
        StorageBookBehaviour behaviour = StorageBookBehaviours.get(type);
        BlockPos pos = lectern.getBlockPos();
        boolean used = false;
        for (LibraryControllerBlockEntity.BookPlace place : library.typeBooks(type, entry.filter()))
        {
            ItemStack book = place.shelf().getBook(place.slot());
            boolean changed = held.isEmpty()
                    ? placed(level, book, pos, copy -> behaviour.useWithoutItemPlaced(copy, level, pos, player) != InteractionResult.PASS)
                    : placed(level, book, pos, copy -> behaviour.useItemOnPlaced(held, copy, level, pos, player, hand).consumesAction());
            if (!changed) continue;
            place.shelf().bookUpdated(place.slot());
            used = true;
            if (!held.isEmpty()) break;
        }
        lectern.refresh(level, true);
        return used;
    }

    public static boolean attackType(ServerLevel level, Player player, ReadingLecternBlockEntity lectern)
    {
        DrawerEntry entry = lectern.typeSelection();
        LibraryControllerBlockEntity library = lectern.library(level, lectern.getBlockPos());
        TransportType<?> type = entry == null ? null : entry.transportType();
        if (type == null || library == null) return false;
        StorageBookBehaviour behaviour = StorageBookBehaviours.get(type);
        BlockPos pos = lectern.getBlockPos();
        boolean used = false;
        for (LibraryControllerBlockEntity.BookPlace place : library.typeBooks(type, entry.filter()))
        {
            ItemStack book = place.shelf().getBook(place.slot());
            if (!placed(level, book, pos, copy -> behaviour.leftClickPlaced(copy, level, pos, player))) continue;
            place.shelf().bookUpdated(place.slot());
            used = true;
            break;
        }
        lectern.refresh(level, true);
        return used;
    }

    // Sneak + an arrow or page key: turns the open book's own pages (a Ledger's trades), if it has any
    public static boolean turnBookPage(ServerLevel level, int direction, ReadingLecternBlockEntity lectern)
    {
        ReadingLecternBlockEntity.Page page = lectern.currentPage();
        if (page == null || page.bookPage() >= 0) return false;
        ItemStack book = page.shelf().getBook(page.slot());
        if (!(book.getItem() instanceof IPageable pageable) || pageable.getPageCount(book) <= 1) return false;
        pageable.setPage(book, pageable.nextPage(book, direction));
        done(level, page.shelf(), page.slot(), lectern);
        return true;
    }

    private static void done(ServerLevel level, BookcaseBlockEntity shelf, int slot, ReadingLecternBlockEntity lectern)
    {
        shelf.bookUpdated(slot);
        lectern.refresh(level, true);
    }

    // ---- An empty hand on a page of items ----

    // Over the hotbar: "Iron Ingot: 1,234 in the library" (a card catalog item), or "Cobblestone: 24 on this page,
    // 1,234 in the library" (a book's page; without a library just the page)
    public static void tellStock(ServerLevel level, Player player, ReadingLecternBlockEntity lectern)
    {
        // Counted again now (it's otherwise refreshed every few seconds)
        lectern.refresh(level, false);
        ItemStack shown = lectern.getShown();
        if (shown.isEmpty()) return;
        String key = "message." + BibliomaniaReferences.MODID + ".lectern.";
        if (lectern.getShownBookPage() == ReadingLecternBlockEntity.WHOLE_LIBRARY)
        {
            player.sendOverlayMessage(Component.translatable(key + "stock", shown.getHoverName(), String.format("%,d", lectern.getShownAmount())));
            return;
        }
        LibraryControllerBlockEntity library = lectern.library(level, lectern.getBlockPos());
        String onPage = String.format("%,d", lectern.getShownAmount());
        if (library == null) player.sendOverlayMessage(Component.translatable(key + "page", shown.getHoverName(), onPage));
        else player.sendOverlayMessage(Component.translatable(key + "page_stock", shown.getHoverName(), onPage,
                String.format("%,d", library.countMatching(shown, true))));
    }

    // ---- Crafting Book ----

    // Right-click with an item: one goes into the book's selected slot (sneaking: the whole held stack; LecternEvents
    // lets that sneaking click reach the lectern)
    private static boolean useCrafting(ServerLevel level, Player player, ItemStack held, ItemStack book)
    {
        if (held.isEmpty()) return false;
        CraftingContents contents = CraftingBookItem.contents(book);
        // MowLib's Tag Getter: the selected slot stands for its tag (what the slot held comes back)
        if (held.getItem() instanceof TagGetterItem)
        {
            int slot = contents.selected();
            CraftingContents tagged = CraftingBookItem.withTagFrom(contents, slot, held);
            if (tagged == null) return false;
            CraftingContents.Extracted out = contents.extract(slot, Integer.MAX_VALUE);
            if (!out.stack().isEmpty()) StorageInteractions.giveToPlayer(player, out.stack());
            CraftingBookItem.setContents(book, CraftingBookItem.withTagFrom(out.contents(), slot, held), level);
            player.sendOverlayMessage(CraftingBookItem.slotLine(CraftingBookItem.contents(book), slot));
            return true;
        }
        CraftingContents.Inserted inserted = contents.insert(contents.selected(), ItemResource.of(held), player.isShiftKeyDown() ? held.getCount() : 1);
        if (inserted.count() <= 0) return false;
        CraftingBookItem.setContents(book, inserted.contents(), level);
        held.consume(inserted.count(), player);
        return true;
    }

    // A redstone pulse on a lectern with a Crafting Book open: one craft, the result into the library
    public static boolean redstoneCraft(ServerLevel level, ReadingLecternBlockEntity lectern)
    {
        if (!lectern.isBookOpen(level)) return false;
        ReadingLecternBlockEntity.Page page = lectern.currentPage();
        if (page == null || page.bookPage() >= 0) return false;
        ItemStack book = page.shelf().getBook(page.slot());
        if (!(book.getItem() instanceof CraftingBookItem)) return false;
        boolean crafted = craft(level, lectern, book, null);
        if (crafted) done(level, page.shelf(), page.slot(), lectern);
        return crafted;
    }

    // One craft from the book, topped up from the lectern's library (CraftingBookCrafting). The result goes to the
    // player, or with no player (redstone) into the library; the recipe's leftovers (empty buckets...) go into the
    // library. Whatever the library can't take drops on the lectern.
    private static boolean craft(ServerLevel level, ReadingLecternBlockEntity lectern, ItemStack book, @Nullable Player player)
    {
        BlockPos pos = lectern.getBlockPos();
        LibraryControllerBlockEntity library = lectern.library(level, pos);
        CraftingContents contents = CraftingBookItem.contents(book);
        // A sneaking player: up to a stack of the result; otherwise (and redstone) once
        int aim = player != null && player.isShiftKeyDown() ? CraftingBookCrafting.stackOf(contents) : 1;
        CraftingBookCrafting.CraftedMany crafted = CraftingBookCrafting.craftUpTo(level, contents, library, pos, aim);
        if (crafted.times() <= 0)
        {
            level.playSound(null, pos, SoundEvents.BUNDLE_INSERT_FAIL, SoundSource.BLOCKS, 0.8f, 1f);
            return false;
        }
        CraftingBookItem.setContents(book, crafted.contents(), level);
        List<ItemStack> toLibrary = new ArrayList<>(crafted.leftovers());
        for (ItemStack result : crafted.results())
        {
            if (player != null) StorageInteractions.giveToPlayer(player, result);
            else toLibrary.add(result);
        }
        for (ItemStack stack : toLibrary)
        {
            ItemStack rest = library == null ? stack : LibraryDeposit.store(library, stack, pos);
            if (!rest.isEmpty()) Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 1.1, pos.getZ() + 0.5, rest);
        }
        level.playSound(null, pos, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 1f, 0.8f);
        return true;
    }

    // ---- Storage books: their placed actions on a copy ----

    // Returns true if the book's contents changed.
    // A storage book's placed actions need its block entity: a copy is made from the book (at the lectern's position,
    // never added to the level), the action runs on it, and its contents (mowlib:transport_contents) are copied back
    // onto the shelved book. (BookBlock#updateThickness won't touch the lectern's block.)
    // Function<A, B>: a lambda taking an A and returning a B (here: the copy in, "did it do something" out)
    private static boolean placed(ServerLevel level, ItemStack book, BlockPos pos, Function<StorageBookBlockEntity, Boolean> action)
    {
        if (!(book.getItem() instanceof StorageBookItem item)) return false;
        StorageBookBlock block = item.book();
        BlockState state = block.defaultBlockState();
        BlockEntity created = block.newBlockEntity(pos, state);
        if (!(created instanceof StorageBookBlockEntity copy)) return false;
        copy.setLevel(level);
        copy.applyComponentsFromItemStack(book);
        if (!action.apply(copy)) return false;
        @Nullable TransportContents<?> before = book.get(MowLibDataComponents.TRANSPORT_CONTENTS.get());
        @Nullable TransportContents<?> contents = copy.toItem().get(MowLibDataComponents.TRANSPORT_CONTENTS.get());
        if (contents == null) book.remove(MowLibDataComponents.TRANSPORT_CONTENTS.get());
        else book.set(MowLibDataComponents.TRANSPORT_CONTENTS.get(), contents);
        // Only counts if the book's contents really changed (a full book clicked with a full bucket did nothing)
        return !java.util.Objects.equals(before, contents);
    }

    // ---- Farmer's Almanac ----

    private static boolean useCrop(ServerLevel level, Player player, InteractionHand hand, ItemStack held, ItemStack book, BlockPos pos)
    {
        CropContents contents = CropBookItem.contents(book);
        if (CropBookActions.isBoneMeal(held))
        {
            CropBookActions.BoneMeal grown = CropBookActions.boneMeal(contents, level.getRandom());
            if (grown == null) return false;
            CropBookItem.setContents(book, grown.contents());
            for (ItemStack drop : grown.drops()) StorageInteractions.giveToPlayer(player, drop);
            held.consume(1, player);
            level.levelEvent(LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, 15);
            return true;
        }
        CropContents watered = CropBookActions.useBucket(contents, held);
        if (watered != null)
        {
            CropBookItem.setContents(book, watered);
            player.setItemInHand(hand, ItemUtils.createFilledResult(held, player, CropBookActions.bucketAfter(held)));
            level.playSound(null, pos, watered.water() ? SoundEvents.BUCKET_EMPTY : SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 1f, 1f);
            return true;
        }
        CropContents planted = CropBookActions.insert(contents, held);
        if (planted == null) return false;
        CropBookItem.setContents(book, planted);
        held.consume(1, player);
        level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1f, 1f);
        return true;
    }

    private static boolean harvestCrop(ServerLevel level, Player player, ItemStack book, BlockPos pos)
    {
        CropContents contents = CropBookItem.contents(book);
        CropProfile profile = contents.profile();
        ItemStack tool = player.getMainHandItem();
        if (profile == null || !contents.grown() || !profile.canHarvestWith(tool)) return false;
        if (profile.tree() != null) tool.hurtAndBreak(1, player, InteractionHand.MAIN_HAND);
        for (ItemStack drop : CropBookActions.harvest(level, contents, pos, tool, player))
        {
            StorageInteractions.giveToPlayer(player, drop);
        }
        CropBookItem.setContents(book, contents.withStage(0));
        return true;
    }

    // ---- Trader's Ledger ----

    private static boolean useLedger(ServerLevel level, Player player, ItemStack held, ItemStack book, BlockPos pos)
    {
        VillagerContents contents = VillagerBookItem.contents(book);
        if (!contents.hasVillager()) return false;
        if (VillagerBookActions.isUpgrade(held))
        {
            VillagerContents upgraded = VillagerBookActions.applyUpgrade(contents, held);
            level.playSound(null, pos, upgraded != null ? SoundEvents.VILLAGER_CELEBRATE : SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 1f, 1f);
            if (upgraded == null) return false;
            VillagerBookItem.setContents(book, upgraded);
            held.consume(1, player);
            return true;
        }
        if (!VillagerBookActions.isPrice(contents, held)) return false;
        VillagerBookActions.Trade trade = VillagerBookActions.trade(level, player, contents);
        level.playSound(null, pos, trade != null ? SoundEvents.VILLAGER_YES : SoundEvents.VILLAGER_NO, SoundSource.BLOCKS, 1f, 1f);
        if (trade == null) return false;
        VillagerBookItem.setContents(book, trade.contents());
        StorageInteractions.giveToPlayer(player, trade.result());
        return true;
    }
}
