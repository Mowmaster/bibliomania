package com.mowmaster.bibliomania.Blocks.Book;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;

import java.util.function.Supplier;

// Wool under a working book keeps it quiet: a block of wool (#minecraft:wool) under a placed Bestiary, Book of Essence
// or Farmer's Almanac, or under the Reading Lectern showing one, and its kills (the temporary mobs' hurt and death
// sounds), shearing, milking, harvests and egg drops make no sound; nor does a dispenser working it.
// The places that act as a book at a spot (the placed books, the lectern, the dispenser jobs) run the action through
// quietly(woolUnder(...), ...), and the code that plays those sounds asks muted(). A book used from an inventory is
// never muted (the player stands wherever they like). Server thread only, one action at a time (as MobBookActions'
// kill redirect), so a plain counter will do: a count rather than a true/false, so a quiet action inside another one
// doesn't turn the sound back on when it ends.
public final class BookSounds
{
    private BookSounds() {}

    private static int muting;

    // Whether the block below `pos` is wool
    public static boolean woolUnder(Level level, BlockPos pos)
    {
        return level.getBlockState(pos.below()).is(BlockTags.WOOL);
    }

    // Whether the action running now is a muted book's
    public static boolean muted()
    {
        return muting > 0;
    }

    // Runs `action` and returns what it returns, with the books' sounds off while it runs if `mute`.
    // try/finally: the count goes back down however the action ends (even if it throws).
    public static <T> T quietly(boolean mute, Supplier<T> action)
    {
        if (!mute) return action.get();
        muting++;
        try
        {
            return action.get();
        }
        finally
        {
            muting--;
        }
    }

    // level.playSound for everyone, unless the action running now is muted
    public static void play(Level level, BlockPos pos, SoundEvent sound, SoundSource source, float volume, float pitch)
    {
        if (!muted()) level.playSound(null, pos, sound, source, volume, pitch);
    }
}
