package com.mowmaster.bibliomania.Blocks.Redstone;

import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;

// A block entity whose redstone mode (RedstoneMode) the Redstone Controller switches. The face is the one clicked:
// the Storage Detector keeps a mode per face; the Requestor and Dispenser have one for the whole block and ignore it.
public interface RedstoneControllable
{
    RedstoneMode redstoneMode(Direction face);

    // Saves and syncs the new mode (and acts on it straight away if it needs to)
    void setRedstoneMode(Direction face, RedstoneMode mode);

    // What the mode (of that face) does now, for the controller's message, e.g. "Works every 2 seconds while powered"
    Component describeRedstone(Direction face);
}
