package com.mowmaster.bibliomania.Blocks.Book;

import com.mowmaster.bibliomania.BibliomaniaTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.common.ItemAbilities;

// What a tool (held, or in a dispenser) can do to a book: kill a Bestiary's or Book of Essence's mobs, shear them,
// harvest a Farmer's Almanac's crop or tree, strip its logs. Each is asked of the item itself where the game has a way
// to ask: NeoForge's item abilities (ItemStack#canPerformAction, which any mod's tool can answer for its own items) or
// vanilla's tool components. So a mod's tool that works like a vanilla one in the world works on the books too, tagged
// or not. A tag only where there's nothing to ask: attacking (any item can hit a mob, so no ability says "a weapon").
public final class BookTools
{
    private BookTools() {}

    // Kills a book's mobs: anything in #bibliomania:book_weapons (swords, axes, spears, the mace, the trident, and all
    // of NeoForge's c:tools/melee_weapon, the tag weapon mods put their weapons in)
    public static boolean isWeapon(ItemStack stack)
    {
        return stack.is(BibliomaniaTags.BOOK_WEAPONS);
    }

    // Shears a book's mobs (sheep, snow golems; a mooshroom is shear-killed): NeoForge's SHEARS_HARVEST, the shears'
    // right-click harvest (a full beehive; the leads off a mob)
    public static boolean shearsMobs(ItemStack stack)
    {
        return stack.canPerformAction(ItemAbilities.SHEARS_HARVEST);
    }

    // Shears a tree's leaves off: NeoForge's SHEARS_DIG, what decides whether mined leaves drop themselves (on NeoForge
    // vanilla's leaf loot asks it)
    public static boolean shearsLeaves(ItemStack stack)
    {
        return stack.canPerformAction(ItemAbilities.SHEARS_DIG);
    }

    // Cuts a tree down for its logs: the right tool to mine that log. isCorrectToolForDrops asks the item's
    // minecraft:tool component, whose rules say what it mines (an axe's: #minecraft:mineable/axe, as a paxel's does).
    public static boolean cutsLogs(ItemStack stack, Block log)
    {
        return stack.isCorrectToolForDrops(log.defaultBlockState());
    }

    // Strips a tree's logs (an Almanac gives stripped logs).
    // Stonecutter: 26.3 moved stripping into vanilla's minecraft:block_transformer component (what an axe does to blocks
    // it's used on: an axe's is the minecraft:axe transformer) and NeoForge dropped AXE_STRIP; 26.1 still has AXE_STRIP
    public static boolean strips(ItemStack stack)
    {
        //? if >=26.3 {
        return hasTransformer(stack, net.minecraft.world.item.component.BlockTransformers.AXE);
        //?} else
        //return stack.canPerformAction(ItemAbilities.AXE_STRIP);
    }

    // Harvests an Almanac's crop: a hoe. 26.3: its block transformer is vanilla's minecraft:hoe (tilling); 26.1:
    // NeoForge's HOE_TILL
    public static boolean harvestsCrops(ItemStack stack)
    {
        //? if >=26.3 {
        return hasTransformer(stack, net.minecraft.world.item.component.BlockTransformers.HOE);
        //?} else
        //return stack.canPerformAction(ItemAbilities.HOE_TILL);
    }

    // Any tool a tree takes (its logs or leaves), to tell whether a dispensed item is meant for the Almanac at all
    public static boolean isTreeTool(ItemStack stack)
    {
        return shearsLeaves(stack) || cutsLogs(stack, Blocks.OAK_LOG);
    }

    // Anything a book job uses (BookToolDispensing gives these dispenser behaviours)
    public static boolean isBookTool(ItemStack stack)
    {
        return isWeapon(stack) || shearsMobs(stack) || harvestsCrops(stack) || isTreeTool(stack);
    }

    //? if >=26.3 {
    // Whether the item's block transformer is that one (a Holder: the entry in the minecraft:block_transformer registry,
    // which is data, so is(key) compares registry ids)
    private static boolean hasTransformer(ItemStack stack,
                                          net.minecraft.resources.ResourceKey<net.minecraft.core.component.BlockTransformer> kind)
    {
        net.minecraft.core.Holder<net.minecraft.core.component.BlockTransformer> transformer =
                stack.get(net.minecraft.core.component.DataComponents.BLOCK_TRANSFORMER);
        return transformer != null && transformer.is(kind);
    }
    //?}
}
