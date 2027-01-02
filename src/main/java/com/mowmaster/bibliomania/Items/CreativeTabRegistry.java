package com.mowmaster.bibliomania.Items;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.BlockRegistry;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.registry.MowLibDataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ItemLike;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

public class CreativeTabRegistry
{
    public static final DeferredRegister<CreativeModeTab> TABS = DeferredRegister.create(Registries.CREATIVE_MODE_TAB, BibliomaniaReferences.MODID);

    // Every book in each size its recipes make, then the crafting materials.
    // Books: (8 pages plain; copper 12, iron 16, gold 24, as in 1.20; diamond 32, netherite 48, nether star 64)
    public static final DeferredHolder<CreativeModeTab, CreativeModeTab> BIBLIOMANIA_TAB = TABS.register("bibliomania", () -> CreativeModeTab.builder()
            .title(Component.translatable("itemGroup.bibliomania"))
            .icon(() -> new ItemStack(BlockRegistry.LEATHER_BOOK.get()))
            .displayItems((parameters, output) -> {
                for (int pages : List.of(8, 12)) output.accept(book(BlockRegistry.GRASS_BOOK.get(), pages));
                for (int pages : List.of(8, 12, 16)) output.accept(book(BlockRegistry.WOOL_BOOK.get(), pages));
                for (int pages : List.of(8, 12, 16, 24)) output.accept(book(BlockRegistry.LEATHER_BOOK.get(), pages));
                for (int pages : List.of(8, 12, 16, 24, 32)) output.accept(book(BlockRegistry.PHANTOM_BOOK.get(), pages));
                for (int pages : List.of(8, 12, 16, 24, 32, 48)) output.accept(book(BlockRegistry.SHULKER_BOOK.get(), pages));
                for (int pages : List.of(8, 12, 16, 24, 32, 48, 64)) output.accept(book(BlockRegistry.BOSS_BOOK.get(), pages));
                output.accept(BlockRegistry.DEATH_BOOK.get());
                output.accept(BlockRegistry.BREAKFAST_BOOK.get());
                output.accept(BlockRegistry.BUILDER_BOOK.get());
                output.accept(BlockRegistry.COMPACTING_BOOK.get());
                output.accept(BlockRegistry.CRAFTING_BOOK.get());
                // Each Mass Book at every tier its storage book can be made with (grass: none and copper ... boss: all seven)
                for (int cover = 0; cover < BlockRegistry.MASS_BOOKS.size(); cover++)
                {
                    for (int tier = 0; tier <= Math.min(cover + 1, com.mowmaster.bibliomania.Blocks.MassBook.MassContents.MAX_TIER); tier++)
                    {
                        ItemStack mass = new ItemStack(BlockRegistry.MASS_BOOKS.get(cover).get());
                        com.mowmaster.bibliomania.Blocks.MassBook.MassBookItem.setContents(mass,
                                com.mowmaster.bibliomania.Blocks.MassBook.MassContents.EMPTY.withTier(tier));
                        output.accept(mass);
                    }
                }
                output.accept(BlockRegistry.MOB_BOOK.get());
                output.accept(BlockRegistry.ESSENCE_BOOK.get());
                output.accept(BlockRegistry.VILLAGER_BOOK.get());
                output.accept(BlockRegistry.BARTER_BOOK.get());
                output.accept(BlockRegistry.CROP_BOOK.get());
                output.accept(BlockRegistry.FLUID_BOOK.get());
                output.accept(BlockRegistry.EXPERIENCE_BOOK.get());
                output.accept(BlockRegistry.ENERGY_BOOK.get());
                output.accept(BlockRegistry.BOOKCASE.get());
                output.accept(BlockRegistry.HALF_BOOKCASE.get());
                output.accept(BlockRegistry.READING_LECTERN.get());
                output.accept(BlockRegistry.HALF_READING_LECTERN.get());
                output.accept(BlockRegistry.LIBRARY_CONTROLLER.get());
                for (var catalog : BlockRegistry.CARD_CATALOGS) output.accept(catalog.get());
                output.accept(BlockRegistry.STORAGE_DEPOSIT.get());
                output.accept(BlockRegistry.STORAGE_DEPOSIT_FULL.get());
                output.accept(BlockRegistry.STORAGE_ACCESS_POINT.get());
                output.accept(BlockRegistry.STORAGE_DETECTOR.get());
                output.accept(BlockRegistry.STORAGE_CRAFTER.get());
                output.accept(BlockRegistry.STORAGE_REQUESTOR.get());
                output.accept(BlockRegistry.STORAGE_DISPENSER.get());
                // var: the compiler works out the type (DeferredItem<? extends Item>) from the list
                for (var item : ItemRegistry.MATERIALS) output.accept(item.get());
            }).build());

    private static ItemStack book(ItemLike book, int pages)
    {
        ItemStack stack = new ItemStack(book);
        stack.set(MowLibDataComponents.PAGED_CONTENTS.get(), PagedContents.empty(pages));
        return stack;
    }

    public static void register(IEventBus eventBus)
    {
        TABS.register(eventBus);
    }
}
