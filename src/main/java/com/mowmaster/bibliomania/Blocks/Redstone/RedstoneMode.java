package com.mowmaster.bibliomania.Blocks.Redstone;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.ServerConfig;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

import java.util.Locale;

// How a block with redstone uses it (the Redstone Controller switches it: Items/RedstoneControllerItem). What each
// mode means is the block's own (RedstoneControllable#describeRedstone):
// - Storage Detector (each face): DEFAULT signals while fewer than its count are stored, TOGGLED while more than its
//   count are, PULSED gives a short pulse every interval while fewer than its count are
// - Patterned Storage Requestor and Storage Dispenser: DEFAULT works on a redstone signal (as a Dispenser), TOGGLED
//   works every interval while unpowered, PULSED every interval while powered
// The interval is ServerConfig [library] redstoneInterval (ticks, 40 by default).
public enum RedstoneMode
{
    DEFAULT, TOGGLED, PULSED;

    // The next mode round (direction 1), or the one before (-1)
    public RedstoneMode next(int direction)
    {
        RedstoneMode[] modes = values();
        return modes[Math.floorMod(ordinal() + direction, modes.length)];
    }

    // Saved as a number (its place in the list); anything unknown is DEFAULT
    public static RedstoneMode byIndex(int index)
    {
        RedstoneMode[] modes = values();
        return index >= 0 && index < modes.length ? modes[index] : DEFAULT;
    }

    // "default", "toggled", "pulsed": the end of its words' keys
    public String key()
    {
        return name().toLowerCase(Locale.ROOT);
    }

    // What it does on a block of this kind ("detector" or "requestor"), e.g. "Works every 2 seconds while powered".
    // The interval is the synced server setting, so clients say the same as the server.
    public MutableComponent describe(String kind)
    {
        return Component.translatable("redstone." + BibliomaniaReferences.MODID + "." + kind + "." + key(), intervalSeconds());
    }

    // The interval in seconds, as text ("2", "0.5")
    public static String intervalSeconds()
    {
        int ticks = ServerConfig.libraryRedstoneInterval();
        return ticks % 20 == 0 ? Integer.toString(ticks / 20) : String.format(Locale.ROOT, "%.2f", ticks / 20f).replaceAll("0+$", "");
    }
}
