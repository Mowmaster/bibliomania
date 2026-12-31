package com.mowmaster.bibliomania;

import com.mowmaster.bibliomania.ClientSide.StorageCrafterRenderer;
import com.mowmaster.bibliomania.Compat.Curios.CuriosClient;
import net.neoforged.fml.ModList;
import com.mowmaster.bibliomania.Blocks.Requestor.StorageDispenserBlockEntity;
import com.mowmaster.bibliomania.Blocks.Requestor.StorageRequestorBlockEntity;
import com.mowmaster.bibliomania.ClientSide.RequestorRenderer;
import com.mowmaster.bibliomania.ClientSide.CraftingBookRenderer;
import com.mowmaster.bibliomania.ClientSide.StorageDetectorRenderer;
import com.mowmaster.bibliomania.ClientSide.LibraryControllerRenderer;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookTooltip;
import com.mowmaster.bibliomania.ClientSide.ClientMobBookTooltip;
import com.mowmaster.bibliomania.ClientSide.CropBookRenderer;
import com.mowmaster.bibliomania.ClientSide.BarterBookRenderer;
import com.mowmaster.bibliomania.ClientSide.BookcaseRenderer;
import com.mowmaster.bibliomania.ClientSide.ReadingLecternRenderer;
import com.mowmaster.bibliomania.ClientSide.CardCatalogRenderer;
import com.mowmaster.bibliomania.ClientSide.MobBookRenderer;
import com.mowmaster.bibliomania.ClientSide.VillagerBookRenderer;
import com.mowmaster.bibliomania.ClientSide.StorageBookRenderer;
import com.mowmaster.mowlib.client.SpinningItemRenderer;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import com.mowmaster.bibliomania.Atlas.AtlasItem;
import com.mowmaster.bibliomania.ClientSide.AtlasScreen;
import com.mowmaster.bibliomania.ClientSide.BreakfastKeyEating;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.RegisterClientTooltipComponentFactoriesEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;
import net.neoforged.neoforge.client.gui.IConfigScreenFactory;

// This class will not load on dedicated servers. Accessing client side code from here is safe.
@Mod(value = Bibliomania.MODID, dist = Dist.CLIENT)
// You can use EventBusSubscriber to automatically register all static methods in the class annotated with @SubscribeEvent
@EventBusSubscriber(modid = Bibliomania.MODID, value = Dist.CLIENT)
public class BibliomaniaClient {
    public BibliomaniaClient(ModContainer container) {
        // Allows NeoForge to create a config screen for this mod's configs.
        // The config screen is accessed by going to the Mods screen > clicking on your mod > clicking on config.
        // Do not forget to add translations for your config options to the en_us.json file.
        container.registerExtensionPoint(IConfigScreenFactory.class, ConfigurationScreen::new);
        // This player's screen settings (where the Reading Goggles' panels go)
        container.registerConfig(ModConfig.Type.CLIENT, ClientConfig.SPEC);
    }

    @SubscribeEvent
    static void onClientSetup(FMLClientSetupEvent event) {
        // Some client setup code
        Bibliomania.LOGGER.info("HELLO FROM CLIENT SETUP");
        Bibliomania.LOGGER.info("MINECRAFT NAME >> {}", Minecraft.getInstance().getUser().getName());
        // Right-clicking an Atlas at nothing opens its full map
        AtlasItem.setMapOpener(atlas -> Minecraft.getInstance().gui.setScreen(new AtlasScreen(atlas)));
        // The activation key eats from a held Breakfast Club
        BreakfastKeyEating.register();
        // Curios (optional): the Reading Glasses drawn on the head from its slots. ModList.isLoaded checks the mod id
        // before any Curios class is loaded.
        if (ModList.get().isLoaded("curios")) CuriosClient.install();
    }

    // MowLib registers the tint sources (for every IColorableBlock), the page tooltip, the paged_fullness item
    // model property and the page keys. Books only need MowLib's renderer for their type.

    // The spinning item above an open book (BookBlockEntity is an ISpinningItemHolder)
    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event)
    {
        event.registerBlockEntityRenderer(libBlockEntityRegistry.BOOK.get(), SpinningItemRenderer::new);
        // The Compacting Book's open tier (CompactingBookBlockEntity is an ISpinningItemHolder too)
        event.registerBlockEntityRenderer(libBlockEntityRegistry.COMPACTING_BOOK.get(), SpinningItemRenderer::new);
        // A Mass Book's selected variant (MassBookBlockEntity is an ISpinningItemHolder too)
        event.registerBlockEntityRenderer(libBlockEntityRegistry.MASS_BOOK.get(), SpinningItemRenderer::new);
        // A Crafting Book's grid and result on its pages
        event.registerBlockEntityRenderer(libBlockEntityRegistry.CRAFTING_BOOK.get(), CraftingBookRenderer::new);
        // The Bestiary's spinning mob
        event.registerBlockEntityRenderer(libBlockEntityRegistry.MOB_BOOK.get(), MobBookRenderer::new);
        // The Book of Essence's mob (the same renderer: both block entities are IMobBookDisplay)
        event.registerBlockEntityRenderer(libBlockEntityRegistry.ESSENCE_BOOK.get(), MobBookRenderer::new);
        // The fill sphere above the Books of Fluids, Experience and Energy
        event.registerBlockEntityRenderer(libBlockEntityRegistry.STORAGE_BOOK.get(), StorageBookRenderer::new);
        // The Farmer's Almanac's soil and crop
        event.registerBlockEntityRenderer(libBlockEntityRegistry.CROP_BOOK.get(), CropBookRenderer::new);
        // The Trader's Ledger's villager, workstation and trade
        event.registerBlockEntityRenderer(libBlockEntityRegistry.VILLAGER_BOOK.get(), VillagerBookRenderer::new);
        // The Book of Barter's piglin
        event.registerBlockEntityRenderer(libBlockEntityRegistry.BARTER_BOOK.get(), BarterBookRenderer::new);
        // The books standing on a Bookcase's shelves
        event.registerBlockEntityRenderer(libBlockEntityRegistry.BOOKCASE.get(), BookcaseRenderer::new);
        // The Reading Lectern's open page above it: the item spinning, or the book as it looks placed
        event.registerBlockEntityRenderer(libBlockEntityRegistry.READING_LECTERN.get(), ReadingLecternRenderer::new);
        // Card Catalog drawer icons and faces
        event.registerBlockEntityRenderer(libBlockEntityRegistry.CARD_CATALOG.get(), CardCatalogRenderer::new);
        // The Library Controller's end crystal: turning frames round a book
        event.registerBlockEntityRenderer(libBlockEntityRegistry.LIBRARY_CONTROLLER.get(), LibraryControllerRenderer::new);
        // The Patterned Storage Requestor's and Storage Dispenser's pattern on their grid face (one renderer class,
        // made for each block entity type: the <...> says which)
        event.registerBlockEntityRenderer(libBlockEntityRegistry.STORAGE_REQUESTOR.get(), context -> new RequestorRenderer<StorageRequestorBlockEntity>(context));
        event.registerBlockEntityRenderer(libBlockEntityRegistry.STORAGE_DISPENSER.get(), context -> new RequestorRenderer<StorageDispenserBlockEntity>(context));
        event.registerBlockEntityRenderer(libBlockEntityRegistry.STORAGE_DETECTOR.get(), StorageDetectorRenderer::new);
        event.registerBlockEntityRenderer(libBlockEntityRegistry.STORAGE_CRAFTER.get(), StorageCrafterRenderer::new);
    }

    // The Bestiary's and Book of Essence's tooltip data -> the class that draws it
    @SubscribeEvent
    public static void registerTooltips(RegisterClientTooltipComponentFactoriesEvent event)
    {
        event.register(MobBookTooltip.class, ClientMobBookTooltip::new);
    }
}
