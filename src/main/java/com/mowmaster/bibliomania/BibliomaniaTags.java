package com.mowmaster.bibliomania;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

// Our tags. The JSON files are in data/bibliomania/tags/item/, tags/block/ and tags/entity_type/
public class BibliomaniaTags
{
    // Anything that works as a knife in recipes (ours, plus any mod's knife in c:tools/knife)
    public static final TagKey<Item> KNIVES = item("knives");
    // Books that can be crafted into a death book
    public static final TagKey<Item> STORAGE_BOOKS = item("storage_books");

    // Books a library puts on its Chiseled Bookshelves before its Bookcases' item books (enchanted and written books)
    public static final TagKey<Item> LIBRARY_SHELF_BOOKS = item("library_shelf_books");

    // Books that stand on a Bookcase at full thickness, however full they are (the Ledger, the Book of Barter, the
    // Breakfast Club, the Farmer's Almanac, the Book of Essence, the Bestiary, the Book of Death). Their item models
    // pick their thickest model on shelves (display context "none", used only by the Bookcase renderer).
    public static final TagKey<Item> THICK_ON_SHELF = item("thick_on_shelf");

    // Items that kill a Bestiary's or Book of Essence's mobs (Blocks/Book/BookTools: swords, axes, spears, and NeoForge's
    // c:tools/melee_weapon, where weapon mods put theirs). A tag because nothing else says an item is a weapon.
    public static final TagKey<Item> BOOK_WEAPONS = item("book_weapons");

    // Blocks a knife mines quickly
    public static final TagKey<Block> MINEABLE_WITH_KNIFE = block("mineable/knife");
    // Plants that sometimes drop grass fibers when cut with a knife
    public static final TagKey<Block> GRASS_FIBER_PLANTS = block("grass_fiber_plants");

    // Storage containers a library takes in like a Chiseled Bookshelf (chests, barrels, shulker boxes; add any mod's
    // storage block): their slots become library storage (LibraryContainers). Only blocks with an item handler join.
    public static final TagKey<Block> LIBRARY_CONTAINERS = block("library_containers");

    // Mobs a Bestiary won't shear (data/bibliomania/tags/entity_type/mob_book_no_shear.json)
    public static final TagKey<EntityType<?>> MOB_BOOK_NO_SHEAR =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "mob_book_no_shear"));

    private static TagKey<Item> item(String name)
    {
        return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, name));
    }

    private static TagKey<Block> block(String name)
    {
        return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, name));
    }
}
