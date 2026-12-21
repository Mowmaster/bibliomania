package com.mowmaster.bibliomania;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.fml.config.ModConfig;
import net.neoforged.fml.ModContainer;
import net.neoforged.fml.ModList;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.mowmaster.bibliomania.Blocks.BlockRegistry;
import com.mowmaster.bibliomania.Blocks.libBlockEntityRegistry;
import com.mowmaster.bibliomania.Items.CreativeTabRegistry;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.bibliomania.Items.RecipeRegistry;
import com.mowmaster.bibliomania.Items.ItemRegistry;
import com.mowmaster.bibliomania.EventHandlers.BibliomaniaBonusDrops;
import com.mowmaster.bibliomania.EventHandlers.PlayerAttachments;
import com.mowmaster.bibliomania.Reading.BibliomaniaReadings;
import com.mowmaster.bibliomania.Compat.ExtraSlots;
import com.mowmaster.bibliomania.Compat.Curios.CuriosSlots;
import com.mowmaster.mowlib.reading.ReadingSight;

// The value here should match an entry in the META-INF/neoforge.mods.toml file
@Mod(Bibliomania.MODID)
public class Bibliomania {
    // Define mod id in a common place for everything to reference
    public static final String MODID = "bibliomania";
    // Directly reference a slf4j logger
    public static final Logger LOGGER = LogUtils.getLogger();



    // The constructor for the mod class is the first code that is run when your mod is loaded.
    // FML will recognize some parameter types like IEventBus or ModContainer and pass them in automatically.
    public Bibliomania(IEventBus modEventBus, ModContainer modContainer) {
        // Register the commonSetup method for modloading
        modEventBus.addListener(this::commonSetup);

        // Our own registers (blocks, their items, block entities, the old item data id alias, the creative tab)
        ItemRegistry.register(modEventBus);
        BlockRegistry.register(modEventBus);
        libBlockEntityRegistry.register(modEventBus);
        DataComponentRegistry.register(modEventBus);
        RecipeRegistry.register(modEventBus);
        CreativeTabRegistry.register(modEventBus);
        // Data kept on players (the first-join Atlas, a Death Compass waiting for the respawn)
        PlayerAttachments.register(modEventBus);


        // Register ourselves for server and other game events we are interested in.
        // Note that this is necessary if and only if we want *this* class (bibliomania) to respond directly to events.
        // Do not add this line if there are no @SubscribeEvent-annotated functions in this class, like onServerStarting() below.
        NeoForge.EVENT_BUS.register(this);

        // Register the item to a creative tab
        modEventBus.addListener(this::addCreative);

        // Curios (optional): its slots count as worn for the Atlas, the Reading Glasses and the Book of Death.
        // ModList.isLoaded checks the mod id before any Curios class is loaded (see Compat/Curios/CuriosSlots).
        if (ModList.get().isLoaded("curios")) CuriosSlots.install();
        // Reading Glasses (or a Reading Goggles helmet) worn in an extra slot let the player read too, unless that slot
        // is switched to hidden (Curios' eye button: no reading HUD then, and the glasses aren't drawn either). MowLib
        // checks these conditions on both sides; without Curios the list is always empty.
        ReadingSight.addCondition(player -> ExtraSlots.items(player).stream()
                .anyMatch(item -> item.visible() && ReadingSight.grantsReading(item.stack())));

        // Register our mod's ModConfigSpec so that FML can create and load the config file for us
        // Gameplay settings (Bestiary timers), per world and sent to players: see ServerConfig.
        // Stonecutter: 26.3's FML renamed the config types: COMMON -> LOCAL, SERVER -> SYNCED (26.1 keeps SERVER
        // configs in <world>/serverconfig/)
        //? if >=26.3 {
        modContainer.registerConfig(ModConfig.Type.LOCAL, Config.SPEC);
        modContainer.registerConfig(ModConfig.Type.SYNCED, ServerConfig.SPEC);
        //?} else {
        /*modContainer.registerConfig(ModConfig.Type.COMMON, Config.SPEC);
        modContainer.registerConfig(ModConfig.Type.SERVER, ServerConfig.SPEC);
        *///?}
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        // Some common setup code
        LOGGER.info("HELLO FROM COMMON SETUP");

        // Bonus drops for MowLib's handler, and the reading HUD hook. enqueueWork runs them on the main thread (setup
        // events can run on several threads at once).
        // What Bibliomania's blocks show on MowLib's reading HUD
        event.enqueueWork(BibliomaniaReadings::register);
        event.enqueueWork(BibliomaniaBonusDrops::register);

        if (Config.LOG_DIRT_BLOCK.getAsBoolean()) {
            LOGGER.info("DIRT BLOCK >> {}", BuiltInRegistries.BLOCK.getKey(Blocks.DIRT));
        }

        LOGGER.info("{}{}", Config.MAGIC_NUMBER_INTRODUCTION.get(), Config.MAGIC_NUMBER.getAsInt());

        Config.ITEM_STRINGS.get().forEach((item) -> LOGGER.info("ITEM >> {}", item));
    }

    // Add the example block item to the building blocks tab
    private void addCreative(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey() == CreativeModeTabs.BUILDING_BLOCKS) {
            //event.accept(EXAMPLE_BLOCK_ITEM);
        }
    }

    // You can use SubscribeEvent and let the Event Bus discover methods to call
    @SubscribeEvent
    public void onServerStarting(ServerStartingEvent event) {
        // Do something when the server starts
        LOGGER.info("HELLO from server starting");
    }
}
