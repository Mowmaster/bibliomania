package com.mowmaster.bibliomania.api;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

import java.util.Optional;

// How a Card Catalog drawer set with a book looks, and (for a storage book's drawer) what it counts. Given by
// another mod's CatalogType (storage books of its transport type) or CatalogBook (any other book of its own).
// - icon:    the drawer's big icon (an element's dust, a fluid's bucket...)
// - badge:   a small icon in the big one's bottom left corner (usually the book itself), or EMPTY
// - title:   the drawer's name on the reading HUD ("Fire", "Water")
// - subject: a second line on the reading HUD ("Dust"), if any
// - filter:  a storage book's drawer only: the id of the one resource it counts and shows (an element, a fluid),
//            turned back into the resource by CatalogType#resource; empty: the whole type
// A record: an immutable value with these fields, its constructor and getters written by Java.
public record CatalogLook(ItemStack icon, ItemStack badge, Component title, Optional<Component> subject, Optional<Identifier> filter)
{
    // A drawer for the whole type (or a plain book): just an icon and a title
    public static CatalogLook of(ItemStack icon, Component title)
    {
        return new CatalogLook(icon, ItemStack.EMPTY, title, Optional.empty(), Optional.empty());
    }
}
