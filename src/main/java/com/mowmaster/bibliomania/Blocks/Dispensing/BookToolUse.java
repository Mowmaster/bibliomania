package com.mowmaster.bibliomania.Blocks.Dispensing;

import com.mowmaster.bibliomania.Blocks.Book.BookTools;
import com.mowmaster.bibliomania.Blocks.Book.BookSounds;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.CropBook.CropBookActions;
import com.mowmaster.bibliomania.Blocks.CropBook.CropBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.CropBook.CropBookItem;
import com.mowmaster.bibliomania.Blocks.CropBook.CropContents;
import com.mowmaster.bibliomania.Blocks.CropBook.CropProfile;
import com.mowmaster.bibliomania.Blocks.EssenceBook.EssenceBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.EssenceBook.EssenceBookItem;
import com.mowmaster.bibliomania.Blocks.EssenceBook.EssenceContents;
import com.mowmaster.bibliomania.Blocks.Lectern.ReadingLecternBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryDeposit;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookActions;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookContents;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookDrops;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookItem;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookMilking;
import com.mowmaster.mowlib.transport.ExperienceTransportType;
import com.mowmaster.mowlib.transport.TransportTypes;
import com.mowmaster.mowlib.util.MowLibFakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.DispenserBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.transfer.transaction.Transaction;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

// A dispenser (a vanilla Dispenser, or the Storage Dispenser) facing a Bestiary, Book of Essence or Farmer's Almanac
// works it with the item it dispenses, as a player would with that item in hand:
// - a sword: kills one of the book's mobs (Bestiary or Book of Essence)
// - shears: shears the Bestiary's mobs (one is sheared and killed for #shear_kills mobs, mooshrooms); a tree's leaves
// - an empty container the Bestiary's mobs fill (MobBookMilking: a bucket on cows...): one is filled
// - a hoe: harvests a grown crop; an axe (or shears): a grown tree
// The book is either open on a Reading Lectern (the whole book: the shelved one is changed) or placed in front.
// Everything that comes out goes to a library: the lectern's, or the Storage Dispenser's own. A vanilla Dispenser in
// front of a placed book puts it in its own slots instead. All of it or nothing: if it doesn't all fit (or the library
// can't pay for it: LibraryCosts), the job isn't done and the book stays as it was. Experience goes into the library's
// Books of Experience, and what doesn't fit (or any, without a library) is dropped as orbs.
// The tool is worn as a player's would be (shears 1 per use, an axe 1 per tree; swords and hoes not at all), the
// container used up; the dispenser keeps what's left (the Storage Dispenser then stores the filled bucket and loads a
// fresh empty one, see StorageDispenserBlockEntity#dispense).
// Jobs are done as a fake player standing at the dispenser, holding a copy of the item (so its enchantments count:
// Looting on a sword, Fortune on a hoe).
public final class BookToolUse
{
    private BookToolUse() {}

    // Whether it worked, and what's left of the item for the dispenser to keep
    public record Result(boolean worked, ItemStack left) {}

    // null: no such book in front, or this item does nothing to it (the dispenser does what it always does)
    public static @Nullable Result use(BlockSource source, ItemStack stack)
    {
        ServerLevel level = source.level();
        Direction facing = source.state().getValue(DispenserBlock.FACING);
        BlockPos at = source.pos().relative(facing);
        BlockEntity target = level.getBlockEntity(at);
        if (stack.isEmpty() || target == null) return null;

        // A Reading Lectern with a whole book open: the shelved book, and the lectern's library
        if (target instanceof ReadingLecternBlockEntity lectern)
        {
            if (!lectern.isBookOpen(level)) return null;
            ReadingLecternBlockEntity.Page page = lectern.currentPage();
            if (page == null || page.bookPage() >= 0) return null;
            BookcaseBlockEntity shelf = page.shelf();
            ItemStack book = shelf.getBook(page.slot());
            Sink sink = library(level, lectern.library(level, at), at);
            Result result;
            if (book.getItem() instanceof MobBookItem)
            {
                result = mob(level, source, MobBookItem.contents(book), stack, sink, at, changed -> MobBookItem.setContents(book, changed), () -> {});
            }
            else if (book.getItem() instanceof EssenceBookItem)
            {
                result = essence(level, source, EssenceBookItem.contents(book), stack, sink, at, changed -> EssenceBookItem.setContents(book, changed), () -> {});
            }
            else if (book.getItem() instanceof CropBookItem)
            {
                result = crop(level, source, CropBookItem.contents(book), stack, sink, at, changed -> CropBookItem.setContents(book, changed));
            }
            else return null;
            if (result != null && result.worked())
            {
                // The Bookcase saves and tells the library; the lectern shows the change
                shelf.bookUpdated(page.slot());
                lectern.refresh(level, true);
            }
            return result;
        }

        // A placed book: the Storage Dispenser's library, or a vanilla dispenser's own slots
        Sink sink = source.blockEntity() instanceof LibraryMember member
                ? library(level, member.library(level, source.pos()), at)
                : slots(level, source.blockEntity(), at);
        if (target instanceof MobBookBlockEntity book)
        {
            return mob(level, source, book.getContents(), stack, sink, at, book::setContents, book::markKilled);
        }
        if (target instanceof EssenceBookBlockEntity book)
        {
            return essence(level, source, book.getContents(), stack, sink, at, book::setContents, book::markKilled);
        }
        if (target instanceof CropBookBlockEntity book)
        {
            return crop(level, source, book.getContents(), stack, sink, at, book::setContents);
        }
        return null;
    }

    // ---- The jobs (each returns null when the item does nothing to that kind of book) ----

    // Consumer<T>: a function taking the book's changed contents (saving them wherever the book is)
    private static @Nullable Result mob(ServerLevel level, BlockSource source, MobBookContents stored, ItemStack stack, Sink sink,
                                        BlockPos at, Consumer<MobBookContents> save, Runnable killed)
    {
        MobBookContents contents = stored.settle(level.getGameTime());
        Vec3 dropAt = Vec3.atCenterOf(at).add(0, 0.2, 0);
        // A sword: one killed
        if (MobBookActions.isKillWeapon(stack))
        {
            if (contents.adults() <= 0 || contents.type().isEmpty()) return failed(stack);
            ItemStack sword = stack.copy();
            MobBookActions.Collected collected = new MobBookActions.Collected();
            int count = MobBookActions.kill(level, contents, 1, player(level, source, sword), dropAt, collected);
            if (count <= 0 || !sink.deliver(collected.items, collected.experience)) return failed(stack);
            save.accept(contents.withKilled(count));
            killed.run();
            return new Result(true, sword);
        }
        // Shears: one sheared and killed (mooshrooms), or every adult sheared
        if (MobBookActions.isShears(stack))
        {
            ItemStack shears = stack.copy();
            if (MobBookDrops.shearKillFor(contents) != null)
            {
                if (contents.adults() <= 0) return failed(stack);
                MobBookActions.Collected collected = new MobBookActions.Collected();
                MobBookContents after = MobBookActions.shearKill(level, contents, player(level, source, shears), shears, dropAt, collected);
                if (after == contents || !sink.deliver(collected.items, collected.experience)) return failed(stack);
                save.accept(after);
                killed.run();
            }
            else
            {
                if (!MobBookActions.canShear(level, contents)) return failed(stack);
                List<ItemStack> drops = MobBookActions.shear(level, contents, player(level, source, shears), shears, dropAt);
                if (!sink.deliver(drops, 0)) return failed(stack);
                save.accept(contents.withSheared(level.getGameTime()));
            }
            // This hurtAndBreak overload is for items not held by anyone; the lambda runs if they break (nothing to do)
            shears.hurtAndBreak(1, level, null, broken -> {});
            return new Result(true, shears);
        }
        // An empty container its mobs fill (a bucket on cows, a bowl on mooshrooms...): one filled
        MobBookMilking.Milking milking = MobBookMilking.milkingFor(contents, stack);
        if (milking != null)
        {
            if (!MobBookMilking.canMilk(level, contents, stack)) return failed(stack);
            ItemStack containers = stack.copy();
            List<ItemStack> filled = MobBookMilking.milk(level, milking, containers, 1, player(level, source, containers), at);
            if (!sink.deliver(filled, 0)) return failed(stack);
            save.accept(contents.withMilked(level.getGameTime()));
            return new Result(true, containers);
        }
        return null;
    }

    private static @Nullable Result essence(ServerLevel level, BlockSource source, EssenceContents contents, ItemStack stack, Sink sink,
                                            BlockPos at, Consumer<EssenceContents> save, Runnable killed)
    {
        if (!MobBookActions.isKillWeapon(stack)) return null;
        if (contents.stored() <= 0 || contents.type().isEmpty()) return failed(stack);
        ItemStack sword = stack.copy();
        MobBookActions.Collected collected = new MobBookActions.Collected();
        int count = MobBookActions.kill(level, contents.type().get(), contents.appearance(), 1, player(level, source, sword),
                Vec3.atCenterOf(at).add(0, 0.2, 0), collected);
        if (count <= 0 || !sink.deliver(collected.items, collected.experience)) return failed(stack);
        save.accept(contents.withKilled(count));
        killed.run();
        return new Result(true, sword);
    }

    // A hoe harvests a crop; an axe or shears a tree (shears: its leaves). Back to the first stage, as by hand. What
    // counts as each: BookTools (NeoForge's abilities and the tools' own components, so modded tools work too).
    private static @Nullable Result crop(ServerLevel level, BlockSource source, CropContents contents, ItemStack stack, Sink sink,
                                         BlockPos at, Consumer<CropContents> save)
    {
        boolean hoe = BookTools.harvestsCrops(stack);
        if (!hoe && !BookTools.isTreeTool(stack)) return null;
        CropProfile profile = contents.profile();
        if (profile == null || !contents.grown()) return failed(stack);
        boolean tree = profile.tree() != null;
        // Trees take an axe or shears, everything else a hoe
        if (tree ? !profile.canHarvestWith(stack) : !hoe) return failed(stack);
        ItemStack tool = stack.copy();
        List<ItemStack> drops = CropBookActions.harvest(level, contents, at, tool, player(level, source, tool));
        if (drops.isEmpty() || !sink.deliver(drops, 0)) return failed(stack);
        save.accept(contents.withStage(0));
        if (tree) tool.hurtAndBreak(1, level, null, broken -> {});
        BookSounds.play(level, at, SoundEvents.CROP_BREAK, SoundSource.BLOCKS, 1f, 1f);
        return new Result(true, tool);
    }

    private static Result failed(ItemStack stack)
    {
        return new Result(false, stack);
    }

    // The player a job is done as: a fake one at the dispenser (Bibliomania's own name, as there's no owner), holding
    // the item (a copy: wear is done on that copy, which the dispenser then keeps)
    private static MowLibFakePlayer player(ServerLevel level, BlockSource source, ItemStack held)
    {
        MowLibFakePlayer player = new MowLibFakePlayer(level, null, MowLibFakePlayer.profile("[Bibliomania]"));
        player.standOn(source.pos());
        player.holdTool(held);
        return player;
    }

    // ---- Where it goes ----

    // Takes everything (items, experience) or nothing: false if the items don't all fit
    private interface Sink
    {
        boolean deliver(List<ItemStack> items, int experience);
    }

    // Into a library's storage (paid for, LibraryCosts), in one transaction kept only if every item went in; the
    // experience into its Books of Experience, the rest as orbs
    private static Sink library(ServerLevel level, @Nullable LibraryControllerBlockEntity library, BlockPos at)
    {
        return (items, experience) -> {
            if (library == null) return false;
            try (Transaction transaction = Transaction.openRoot())
            {
                for (ItemStack item : items)
                {
                    if (item.isEmpty()) continue;
                    if (LibraryDeposit.insertItems(library, item, at, transaction) < item.getCount()) return false;
                }
                transaction.commit();
            }
            int left = experience;
            if (left > 0)
            {
                try (Transaction transaction = Transaction.openRoot())
                {
                    left -= LibraryDeposit.paidInsert(library, TransportTypes.EXPERIENCE.get(), ExperienceTransportType.EXPERIENCE, left, at, transaction);
                    transaction.commit();
                }
            }
            orbs(level, at, left);
            return true;
        };
    }

    // Into a vanilla dispenser's own nine slots (as DispenserBlockEntity#insertItem fills them: the first empty slot
    // or one with the same item, in order), only if it all fits; the experience as orbs
    private static Sink slots(ServerLevel level, DispenserBlockEntity dispenser, BlockPos at)
    {
        return (items, experience) -> {
            List<ItemStack> copies = new ArrayList<>();
            for (int slot = 0; slot < dispenser.getContainerSize(); slot++) copies.add(dispenser.getItem(slot).copy());
            for (ItemStack item : items)
            {
                ItemStack rest = item.copy();
                for (int slot = 0; slot < copies.size() && !rest.isEmpty(); slot++)
                {
                    ItemStack there = copies.get(slot);
                    if (there.isEmpty())
                    {
                        copies.set(slot, rest.split(Math.min(rest.getCount(), rest.getMaxStackSize())));
                    }
                    else if (ItemStack.isSameItemSameComponents(there, rest))
                    {
                        int moved = Math.min(rest.getCount(), there.getMaxStackSize() - there.getCount());
                        if (moved > 0)
                        {
                            there.grow(moved);
                            rest.shrink(moved);
                        }
                    }
                }
                if (!rest.isEmpty()) return false;
            }
            for (ItemStack item : items) dispenser.insertItem(item.copy());
            orbs(level, at, experience);
            return true;
        };
    }

    // Experience orbs at the book (award splits it into orbs of the usual sizes)
    private static void orbs(ServerLevel level, BlockPos at, int experience)
    {
        if (experience > 0) ExperienceOrb.award(level, Vec3.atCenterOf(at), experience);
    }
}
