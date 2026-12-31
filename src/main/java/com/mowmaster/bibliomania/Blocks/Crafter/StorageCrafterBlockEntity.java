package com.mowmaster.bibliomania.Blocks.Crafter;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookCrafting;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookItem;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingContents;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLink;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.bibliomania.ServerConfig;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.Optional;

// A Storage Crafter: for each of its six faces (by Direction#get3DDataValue: down, up, north, south, west, east) one
// Crafting Book of its library, set by right-clicking the face with that book. The book is told apart by its
// bibliomania:book_id (given to it then if it has none) and found in the library by it, as a Card Catalog drawer finds
// its book; the face's look is that drawer's (DrawerEntry: what the book makes, a crafting table in the corner).
// Redstone (any side): when a signal comes on, every set face's book crafts once into the library
// (CraftingBookCrafting#craftIntoLibrary: its slots topped up from the library, the result and leftovers stored there);
// while the signal stays on, again every interval (ServerConfig [library] redstoneInterval, 40 ticks by default) until
// it goes off. The block's POWERED state is the signal last seen (so loading a powered crafter isn't a new pulse) and
// lights its strips.
// Every couple of seconds each face's count is worked out (how many crafts the library can supply now, or -1 when its
// book isn't in the library), and the face's look follows its book's current recipe; both are synced for the renderer
// (StorageCrafterRenderer) and the reading HUD. The Librarian's Seal locks its faces.
public class StorageCrafterBlockEntity extends CBSyncedBlockEntity implements LibraryMember
{
    private static final int CHECK_TICKS = 40;
    private static final String[] TAGS = {"down", "up", "north", "south", "west", "east"};
    private static final String TAG_NEXT_CRAFT = "next_craft";

    // Each face's book (null: none set)
    private final DrawerEntry[] faces = new DrawerEntry[6];
    // How many crafts each face's book can make from the library now (-1: not found in the library, or not checked yet)
    private final int[] craftable = new int[6];
    // While powered: the game time of the next timed craft
    private long nextCraft;
    private final LibraryLink libraryLink = new LibraryLink(this::sync);

    public StorageCrafterBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.STORAGE_CRAFTER.get(), pos, state);
        Arrays.fill(craftable, -1);
    }

    public @Nullable DrawerEntry face(Direction face)
    {
        return faces[face.get3DDataValue()];
    }

    public int craftable(Direction face)
    {
        return craftable[face.get3DDataValue()];
    }

    // Sets a face to a book (null clears it)
    public void setFace(Direction face, @Nullable DrawerEntry entry)
    {
        int index = face.get3DDataValue();
        faces[index] = entry;
        craftable[index] = -1;
        sync();
        if (level instanceof ServerLevel serverLevel) check(serverLevel);
    }

    // "Chest: crafts once on a redstone pulse, and every 2 seconds while powered (12 can be made now)", "Chest: its
    // Crafting Book isn't in this library", or "No Crafting Book set"
    public Component describe(Direction face)
    {
        int index = face.get3DDataValue();
        String key = "message." + BibliomaniaReferences.MODID + ".crafter.";
        DrawerEntry entry = faces[index];
        if (entry == null) return Component.translatable(key + "empty");
        Component makes = entry.icon().getHoverName();
        if (craftable[index] < 0) return Component.translatable(key + "missing", makes);
        return Component.translatable(key + "set", makes, RedstoneMode.intervalSeconds(), craftable[index]);
    }

    // ---- Redstone and crafting (server) ----

    public void serverTick(ServerLevel level)
    {
        long now = level.getGameTime();
        BlockState state = getBlockState();
        boolean powered = level.hasNeighborSignal(worldPosition);
        boolean was = state.getValue(StorageCrafterBlock.POWERED);
        if (powered != was) level.setBlock(worldPosition, state.setValue(StorageCrafterBlock.POWERED, powered), Block.UPDATE_CLIENTS);
        // The signal just came on: craft now; held on: every interval after that
        if (powered && (!was || now >= nextCraft))
        {
            nextCraft = now + ServerConfig.libraryRedstoneInterval();
            setChanged();
            craftAll(level);
        }
        else if (Math.floorMod(now + worldPosition.asLong(), CHECK_TICKS) == 0) check(level);
    }

    // Every set face's book crafts once; the vanilla Crafter's sound if any did, its fail sound if none could
    private void craftAll(ServerLevel level)
    {
        LibraryControllerBlockEntity library = library(level, worldPosition);
        boolean any = false, tried = false;
        for (DrawerEntry entry : faces)
        {
            if (entry == null || entry.book().isEmpty()) continue;
            tried = true;
            if (library == null) continue;
            LibraryControllerBlockEntity.BookPlace place = library.findBook(entry.book().get());
            if (place != null && CraftingBookCrafting.craftIntoLibrary(level, library, place.shelf(), place.slot(), worldPosition)) any = true;
        }
        if (tried) level.playSound(null, worldPosition, any ? SoundEvents.CRAFTER_CRAFT : SoundEvents.CRAFTER_FAIL, SoundSource.BLOCKS, 0.8f, 1f);
        check(level);
    }

    // Works out each face's count, and keeps its look on its book's current result; tells clients if anything changed
    private void check(ServerLevel level)
    {
        LibraryControllerBlockEntity library = library(level, worldPosition);
        boolean changed = false;
        for (int index = 0; index < 6; index++)
        {
            DrawerEntry entry = faces[index];
            int count = -1;
            if (entry != null && library != null && entry.book().isPresent())
            {
                LibraryControllerBlockEntity.BookPlace place = library.findBook(entry.book().get());
                ItemStack book = place == null ? ItemStack.EMPTY : place.shelf().getBook(place.slot());
                if (book.getItem() instanceof CraftingBookItem)
                {
                    CraftingContents contents = CraftingBookItem.contents(book);
                    count = CraftingBookCrafting.craftableWith(level, contents, library);
                    ItemStack makes = contents.resultStack();
                    if (!makes.isEmpty() && !ItemStack.isSameItemSameComponents(makes, entry.icon()))
                    {
                        ItemStack icon = makes.copyWithCount(1);
                        faces[index] = new DrawerEntry(entry.kind(), icon, entry.badge(), entry.book(), entry.trade(), entry.title(),
                                Optional.of(icon.getHoverName()), entry.tint(), entry.typeId(), entry.fluid());
                        changed = true;
                    }
                }
            }
            if (count != craftable[index])
            {
                craftable[index] = count;
                changed = true;
            }
        }
        if (changed) sync();
    }

    // ---- Library (LibraryMember) ----

    @Override public @Nullable BlockPos getLibrary() { return libraryLink.library(); }
    @Override public void setLibrary(@Nullable BlockPos controller) { libraryLink.setLibrary(controller); }
    @Override public boolean isLocked() { return libraryLink.locked(); }
    @Override public void setLocked(boolean locked) { libraryLink.setLocked(locked); }

    // ---- Saving and syncing ----

    @Override
    protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        for (int index = 0; index < 6; index++)
        {
            if (faces[index] != null) output.store(TAGS[index], DrawerEntry.CODEC, faces[index]);
            output.putInt(TAGS[index] + "_craftable", craftable[index]);
        }
        output.putLong(TAG_NEXT_CRAFT, nextCraft);
        libraryLink.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        for (int index = 0; index < 6; index++)
        {
            faces[index] = input.read(TAGS[index], DrawerEntry.CODEC).orElse(null);
            craftable[index] = input.getIntOr(TAGS[index] + "_craftable", -1);
        }
        nextCraft = input.getLongOr(TAG_NEXT_CRAFT, 0L);
        libraryLink.load(input);
    }
}
