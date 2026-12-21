package com.mowmaster.bibliomania.Blocks.Detector;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneControllable;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import com.mowmaster.bibliomania.ServerConfig;
import com.mowmaster.mowlib.blockentity.CBSyncedBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLink;
import com.mowmaster.bibliomania.Blocks.Library.LibraryMember;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.mowlib.transport.TransportTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;

// A Storage Detector: for each of its six faces (by Direction#get3DDataValue: down, up, north, south, west, east) the
// item it watches, a count and a redstone mode (RedstoneMode, switched with the Redstone Controller); its library link
// and lock. It asks its library how many of each face's item it holds (exactly that item, components and all):
// - DEFAULT: the face is lit (and signals) while fewer than the count are stored (the count is 1 to start with: lit
//   once there are none left)
// - TOGGLED: lit while more than the count are stored
// - PULSED: every interval (ServerConfig [library] redstoneInterval) it checks, and while fewer than the count are
//   stored the face gives a pulse of PULSE_TICKS
// The first two are checked once a second; the faces' looks and signals are the block's state
// (StorageDetectorBlock#setFaces).
public class StorageDetectorBlockEntity extends CBSyncedBlockEntity implements LibraryMember, RedstoneControllable
{
    private static final int CHECK_TICKS = 20;
    // How long a pulse lasts: 2 ticks, one redstone tick (an observer's pulse)
    private static final int PULSE_TICKS = 2;
    // The count goes no higher than this (a library can hold more, but a face only needs to say "more than a lot")
    public static final int MAX_COUNT = 1_000_000_000;
    private static final String[] TAGS = {"down", "up", "north", "south", "west", "east"};

    private final ItemStack[] items = new ItemStack[6];
    private final int[] counts = new int[6];
    private final RedstoneMode[] modes = new RedstoneMode[6];
    // PULSED faces: the game time their pulse ends (not saved: a pulse cut short by unloading just ends)
    private final long[] pulseEnds = new long[6];
    private final LibraryLink libraryLink = new LibraryLink(this::sync);

    public StorageDetectorBlockEntity(BlockPos pos, BlockState state)
    {
        super(libBlockEntityRegistry.STORAGE_DETECTOR.get(), pos, state);
        Arrays.fill(items, ItemStack.EMPTY);
        Arrays.fill(counts, 1);
        Arrays.fill(modes, RedstoneMode.DEFAULT);
    }

    public ItemStack item(Direction face)
    {
        return items[face.get3DDataValue()];
    }

    public int count(Direction face)
    {
        return counts[face.get3DDataValue()];
    }

    // Sets a face to watch this item (one of it, its look only), counting from 1 again; EMPTY clears it. The face's
    // redstone mode stays as it was.
    public void setItem(Direction face, ItemStack stack)
    {
        int index = face.get3DDataValue();
        items[index] = stack.isEmpty() ? ItemStack.EMPTY : stack.copyWithCount(1);
        counts[index] = 1;
        changed();
    }

    // Changes a face's count by `by` (0 to MAX_COUNT); returns the new count
    public int adjustCount(Direction face, int by)
    {
        int index = face.get3DDataValue();
        counts[index] = (int) Math.clamp((long) counts[index] + by, 0, MAX_COUNT);
        changed();
        return counts[index];
    }

    private void changed()
    {
        sync();
        if (level instanceof ServerLevel serverLevel) check(serverLevel, false);
    }

    // ---- Redstone mode (the Redstone Controller: one per face) ----

    @Override
    public RedstoneMode redstoneMode(Direction face)
    {
        return modes[face.get3DDataValue()];
    }

    @Override
    public void setRedstoneMode(Direction face, RedstoneMode mode)
    {
        int index = face.get3DDataValue();
        modes[index] = mode;
        pulseEnds[index] = 0;
        changed();
    }

    @Override
    public Component describeRedstone(Direction face)
    {
        return describe(face);
    }

    // "Iron Ingot: a signal while fewer than 5 are stored" (the face's mode, with its item and count), or "No item set"
    public Component describe(Direction face)
    {
        int index = face.get3DDataValue();
        if (items[index].isEmpty()) return Component.translatable("message." + BibliomaniaReferences.MODID + ".detector.empty");
        return Component.translatable("message." + BibliomaniaReferences.MODID + ".detector." + modes[index].key(),
                items[index].getHoverName(), counts[index], RedstoneMode.intervalSeconds());
    }

    // ---- The check (server) ----

    public void serverTick(ServerLevel level)
    {
        long now = level.getGameTime();
        boolean regular = Math.floorMod(now + worldPosition.asLong(), CHECK_TICKS) == 0;
        boolean pulseTime = now % ServerConfig.libraryRedstoneInterval() == 0;
        // Only faces in the PULSED mode care about the interval and about their pulse ending
        boolean pulseStarts = false, pulseOver = false;
        for (int index = 0; index < 6; index++)
        {
            if (modes[index] != RedstoneMode.PULSED || items[index].isEmpty()) continue;
            pulseStarts |= pulseTime;
            pulseOver |= pulseEnds[index] == now;
        }
        if (regular || pulseStarts || pulseOver) check(level, pulseStarts);
    }

    // Works out each face's look (NONE with no item; OFF with no library, or when it shouldn't signal; ON when it
    // should) and puts them in the block's state. pulseTime: the PULSED faces check their stock and may start a pulse.
    private void check(ServerLevel level, boolean pulseTime)
    {
        LibraryControllerBlockEntity library = library(level, worldPosition);
        long now = level.getGameTime();
        DetectorFace[] faces = new DetectorFace[6];
        for (Direction face : Direction.values())
        {
            int index = face.get3DDataValue();
            ItemStack wanted = items[index];
            DetectorFace shown;
            if (wanted.isEmpty()) shown = DetectorFace.NONE;
            else if (library == null) shown = DetectorFace.OFF;
            else if (modes[index] == RedstoneMode.PULSED)
            {
                if (pulseTime && stocked(library, wanted) < counts[index]) pulseEnds[index] = now + PULSE_TICKS;
                shown = now < pulseEnds[index] ? DetectorFace.ON : DetectorFace.OFF;
            }
            else
            {
                long stocked = stocked(library, wanted);
                boolean signal = modes[index] == RedstoneMode.TOGGLED ? stocked > counts[index] : stocked < counts[index];
                shown = signal ? DetectorFace.ON : DetectorFace.OFF;
            }
            faces[index] = shown;
        }
        StorageDetectorBlock.setFaces(level, worldPosition, getBlockState(), faces);
    }

    // How many of exactly that item the library holds (typeTotals with a filter: [0] is that resource's total)
    private static long stocked(LibraryControllerBlockEntity library, ItemStack wanted)
    {
        return library.typeTotals(TransportTypes.ITEMS.get(), ItemResource.of(wanted))[0];
    }

    // ---- Library (LibraryMember) ----

    @Override public @Nullable BlockPos getLibrary() { return libraryLink.library(); }
    @Override public void setLibrary(@Nullable BlockPos controller) { libraryLink.setLibrary(controller); }
    @Override public boolean isLocked() { return libraryLink.locked(); }
    @Override public void setLocked(boolean locked) { libraryLink.setLocked(locked); }

    // ---- Saving and syncing (detectors from before counts and modes load with 1 and DEFAULT: as they worked) ----

    @Override
    protected void saveAdditional(ValueOutput output)
    {
        super.saveAdditional(output);
        for (int index = 0; index < 6; index++)
        {
            if (!items[index].isEmpty()) output.store(TAGS[index], ItemStack.OPTIONAL_CODEC, items[index]);
            output.putInt(TAGS[index] + "_count", counts[index]);
            output.putInt(TAGS[index] + "_mode", modes[index].ordinal());
        }
        libraryLink.save(output);
    }

    @Override
    protected void loadAdditional(ValueInput input)
    {
        super.loadAdditional(input);
        for (int index = 0; index < 6; index++)
        {
            items[index] = input.read(TAGS[index], ItemStack.OPTIONAL_CODEC).orElse(ItemStack.EMPTY);
            counts[index] = input.getIntOr(TAGS[index] + "_count", 1);
            modes[index] = RedstoneMode.byIndex(input.getIntOr(TAGS[index] + "_mode", 0));
        }
        libraryLink.load(input);
    }
}
