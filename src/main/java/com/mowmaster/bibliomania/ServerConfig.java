package com.mowmaster.bibliomania;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.ModConfigSpec;

// Gameplay settings, one file per world: <world>/syncedconfig/bibliomania-server.toml.
// A SYNCED config is read by the server and sent to players when they join, so everyone uses the same values.
// Registered in the Bibliomania constructor (modContainer.registerConfig(ModConfig.Type.SYNCED, ...)).
// All times are in ticks (20 ticks = 1 second).
public final class ServerConfig
{
    private ServerConfig() {}

    // push("bestiary") opens a [bestiary] section in the file; pop() closes it
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder().push("bestiary");

    private static final ModConfigSpec.IntValue BREEDING_COOLDOWN = BUILDER
            .comment("Ticks a Bestiary waits between breedings (babies grow up when it ends). Default 6000 = 5 minutes.")
            .defineInRange("breedingCooldown", 6000, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue DROP_INTERVAL = BUILDER
            .comment("Ticks between egg laying / shedding for mobs in a Bestiary (chickens, armadillos...). Default 9000 = 7.5 minutes.")
            .defineInRange("dropInterval", 9000, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue SHEAR_REGROWTH = BUILDER
            .comment("Ticks for sheared mobs in a Bestiary (sheep...) to grow back. Default 2400 = 2 minutes.")
            .defineInRange("shearRegrowth", 2400, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue MILK_COOLDOWN = BUILDER
            .comment("Ticks before mobs in a Bestiary can be milked again (cows, mooshrooms, goats...). Default 0 = no wait, like vanilla.")
            .defineInRange("milkCooldown", 0, 0, Integer.MAX_VALUE);

    // ---- [essence] Book of Essence ----
    // pop() closes [bestiary], push("essence") opens [essence]. A static block runs once, in order with the fields.
    static
    {
        BUILDER.pop().push("essence");
    }

    private static final ModConfigSpec.IntValue ESSENCE_KILLS = BUILDER
            .comment("Kills of the book's mob (with the book in your inventory) for 100% essence. Default 100.")
            .defineInRange("killsRequired", 100, 1, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ESSENCE_SPAWNER_PERCENT = BUILDER
            .comment("Essence (in %) added by right-clicking a spawner of the book's mob. Default 100.")
            .defineInRange("spawnerPercent", 100, 0, 100);

    private static final ModConfigSpec.IntValue ESSENCE_SPAWN_INTERVAL = BUILDER
            .comment("Ticks between spawns once a book has 100% essence. Default 800 = 40 seconds.")
            .defineInRange("spawnInterval", 800, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ESSENCE_SPAWN_MIN = BUILDER
            .comment("Fewest mobs a spawn adds. Default 1.")
            .defineInRange("spawnMin", 1, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ESSENCE_SPAWN_MAX = BUILDER
            .comment("Most mobs a spawn adds. Default 4.")
            .defineInRange("spawnMax", 4, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ESSENCE_MAX_STORED = BUILDER
            .comment("Most mobs a Book of Essence holds. Default 256.")
            .defineInRange("maxStored", 256, 1, Integer.MAX_VALUE);

    private static final ModConfigSpec.ConfigValue<String> ESSENCE_SPEED_ITEM = BUILDER
            .comment("Item that shortens a book's spawn time. Default minecraft:nether_star.")
            .define("speedItem", "minecraft:nether_star");

    private static final ModConfigSpec.DoubleValue ESSENCE_SPEED_PERCENT = BUILDER
            .comment("How much (in %) each speed item shortens the spawn time; each one takes this off the time left by the ones before. Default 2.")
            .defineInRange("speedPercent", 2.0, 0.0, 100.0);

    private static final ModConfigSpec.ConfigValue<String> ESSENCE_SIZE_ITEM = BUILDER
            .comment("Item that raises how many mobs a spawn adds. Default minecraft:heavy_core.")
            .define("sizeItem", "minecraft:heavy_core");

    private static final ModConfigSpec.IntValue ESSENCE_MIN_INCREASE = BUILDER
            .comment("How much each size item raises the fewest mobs per spawn. Default 4.")
            .defineInRange("minIncrease", 4, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ESSENCE_MAX_INCREASE = BUILDER
            .comment("How much each size item raises the most mobs per spawn. Default 4.")
            .defineInRange("maxIncrease", 4, 0, Integer.MAX_VALUE);

    // ---- [storage_books] Books of Fluids, Experience and Energy ----
    static
    {
        BUILDER.pop().push("storage_books");
    }

    private static final ModConfigSpec.IntValue FLUID_CAPACITY = BUILDER
            .comment("How much a Book of Fluids holds, in mB (1000 = a bucket). Default 64000.")
            .defineInRange("fluidCapacity", 64000, 1000, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue EXPERIENCE_CAPACITY = BUILDER
            .comment("How much a Book of Experience holds, in experience points (level 30 is 1395 points). Default 100000.")
            .defineInRange("experienceCapacity", 100000, 1, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue EXPERIENCE_PULL_RANGE = BUILDER
            .comment("How far (in blocks) a placed Book of Experience pulls experience orbs from. 0 = it doesn't. Default 8.")
            .defineInRange("experiencePullRange", 8, 0, 32);

    private static final ModConfigSpec.IntValue ENERGY_CAPACITY = BUILDER
            .comment("How much a Book of Energy holds, in FE. Default 1000000.")
            .defineInRange("energyCapacity", 1000000, 1, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue ENERGY_CHARGE_RATE = BUILDER
            .comment("How much a Book of Energy in your inventory charges your other items, in FE a tick (all items together). Default 2000.")
            .defineInRange("energyChargeRate", 2000, 0, Integer.MAX_VALUE);

    // ---- [crop_book] Farmer's Almanac ----
    static
    {
        BUILDER.pop().push("crop_book");
    }

    private static final ModConfigSpec.DoubleValue CROP_GROW_CHANCE = BUILDER
            .comment("Chance (0 to 1) that a growth chance moves the crop a stage on (times the soil's speed). Placed books get a chance each random tick. Default 0.33.")
            .defineInRange("growChance", 0.33, 0.0, 1.0);

    private static final ModConfigSpec.IntValue CROP_INVENTORY_INTERVAL = BUILDER
            .comment("Ticks between growth chances for a book in a player's inventory. Default 1200 = 1 minute.")
            .defineInRange("inventoryInterval", 1200, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.DoubleValue TREE_GROW_CHANCE = BUILDER
            .comment("Chance (0 to 1) that a growth chance turns a sapling into a tree (times the soil's speed and boosts). Default 0.1.")
            .defineInRange("treeGrowChance", 0.1, 0.0, 1.0);

    private static final ModConfigSpec.DoubleValue TREE_BONE_MEAL_CHANCE = BUILDER
            .comment("Chance (0 to 1) that bone meal turns a sapling into a tree (the bone meal is used either way). Default 0.3.")
            .defineInRange("treeBoneMealChance", 0.3, 0.0, 1.0);

    private static final ModConfigSpec.ConfigValue<String> CROP_BOOST_ITEM = BUILDER
            .comment("Item that boosts a Farmer's Almanac's growth. Default minecraft:nether_star.")
            .define("boostItem", "minecraft:nether_star");

    private static final ModConfigSpec.DoubleValue CROP_BOOST_PERCENT = BUILDER
            .comment("How much (in %) each boost item raises the growth chance, and shortens the inventory timer (each one takes this off the time left by the ones before). Default 10.")
            .defineInRange("boostPercent", 10.0, 0.0, 100.0);

    private static final ModConfigSpec.ConfigValue<String> CROP_YIELD_ITEM = BUILDER
            .comment("Item that makes a Farmer's Almanac's harvests bigger. Default minecraft:heavy_core.")
            .define("yieldItem", "minecraft:heavy_core");

    private static final ModConfigSpec.DoubleValue CROP_YIELD_PERCENT = BUILDER
            .comment("How many more drops (in %) each yield item gives a harvest, added up (2 cores = +50% by default). Default 25.")
            .defineInRange("yieldPercent", 25.0, 0.0, 10000.0);

    // ---- [villager_book] Trader's Ledger ----
    static
    {
        BUILDER.pop().push("villager_book");
    }

    private static final ModConfigSpec.IntValue VILLAGER_RESTOCK = BUILDER
            .comment("Ticks after the first trade until all of a Trader's Ledger's trades restock. Default 12000 = 10 minutes.")
            .defineInRange("restockInterval", 12000, 20, Integer.MAX_VALUE);

    private static final ModConfigSpec.ConfigValue<String> VILLAGER_DISCOUNT_ITEM = BUILDER
            .comment("Item that makes a Trader's Ledger's emerald prices cheaper. Default minecraft:enchanted_golden_apple.")
            .define("discountItem", "minecraft:enchanted_golden_apple");

    private static final ModConfigSpec.IntValue VILLAGER_DISCOUNT_AMOUNT = BUILDER
            .comment("Emeralds each discount item takes off every emerald price. Default 1.")
            .defineInRange("discountAmount", 1, 0, 64);

    private static final ModConfigSpec.IntValue VILLAGER_MAX_DISCOUNTS = BUILDER
            .comment("Most discount items one book takes. Default 10.")
            .defineInRange("maxDiscounts", 10, 0, 1000);

    private static final ModConfigSpec.IntValue VILLAGER_MIN_EMERALD_COST = BUILDER
            .comment("Cheapest an emerald price can be made by discounts. Default 1.")
            .defineInRange("minEmeraldCost", 1, 1, 64);

    private static final ModConfigSpec.ConfigValue<String> VILLAGER_RESTOCK_ITEM = BUILDER
            .comment("Item that makes a Trader's Ledger restock sooner. Default minecraft:nether_star.")
            .define("restockItem", "minecraft:nether_star");

    private static final ModConfigSpec.DoubleValue VILLAGER_RESTOCK_PERCENT = BUILDER
            .comment("How much (in %) each restock item shortens the restock time; each takes this off the time left by the ones before. Default 1.")
            .defineInRange("restockPercent", 1.0, 0.0, 100.0);

    // ---- [barter_book] Book of Barter ----
    static
    {
        BUILDER.pop().push("barter_book");
    }

    private static final ModConfigSpec.IntValue BARTER_INTERVAL = BUILDER
            .comment("Ticks between barters while the book has gold. Default 120 = 6 seconds.")
            .defineInRange("interval", 120, 5, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue BARTER_MAX_GOLD = BUILDER
            .comment("Most gold (ingots; a block is 9) one book holds. Default 4096.")
            .defineInRange("maxGold", 4096, 1, Integer.MAX_VALUE);

    private static final ModConfigSpec.ConfigValue<String> BARTER_SPEED_ITEM = BUILDER
            .comment("Item that makes barters come sooner. Default minecraft:nether_star.")
            .define("speedItem", "minecraft:nether_star");

    private static final ModConfigSpec.DoubleValue BARTER_SPEED_PERCENT = BUILDER
            .comment("How much (in %) each speed item shortens the time between barters; each takes this off the time left by the ones before. Default 5.")
            .defineInRange("speedPercent", 5.0, 0.0, 100.0);

    private static final ModConfigSpec.ConfigValue<String> BARTER_YIELD_ITEM = BUILDER
            .comment("Item that adds one more barter each time (costing one more gold). Default minecraft:heavy_core.")
            .define("yieldItem", "minecraft:heavy_core");

    private static final ModConfigSpec.IntValue BARTER_MAX_YIELDS = BUILDER
            .comment("Most yield items one book takes. Default 8.")
            .defineInRange("maxYields", 8, 0, 1000);

    // ---- [library] Library Controllers: size, and Knowledge Point costs ----
    static
    {
        BUILDER.pop().push("library");
    }

    private static final ModConfigSpec.IntValue LIBRARY_MAX_MEMBERS = BUILDER
            .comment("Most blocks one library can have (Bookcases, lecterns, catalogs...). Default 1024.")
            .defineInRange("maxMembers", 1024, 1, 100000);

    private static final ModConfigSpec.IntValue LIBRARY_LINK_RANGE = BUILDER
            .comment("How far (each way, in blocks) the Librarian's Quill can link a block to a controller. Default 64.")
            .defineInRange("linkRange", 64, 1, 4096);

    // How a transfer's cost is counted
    public enum CostMode
    {
        // The cost once for every insert or extract, however much moves
        PER_TRANSFER,
        // The cost for every unit moved: an item, a bucket (1000 mB) of fluid, 1000 FE, a point of experience
        PER_UNIT
    }

    private static final ModConfigSpec.EnumValue<CostMode> LIBRARY_COST_MODE = BUILDER
            .comment("How insert and extract costs are counted: PER_TRANSFER (once per insert or extract) or PER_UNIT (per item, per",
                    "bucket of fluid, per 1000 FE, per experience point). Default PER_UNIT.")
            .defineEnum("costMode", CostMode.PER_UNIT);

    private static final ModConfigSpec.IntValue LIBRARY_INSERT_COST = BUILDER
            .comment("Knowledge Points (KP) it costs to put something into a library (by a Storage Deposit, an Access Point, a",
                    "Storage Dispenser, a lectern...). 0 = free. Bookcases storing what their own books make never pay. Default 0.")
            .defineInRange("insertCost", 0, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue LIBRARY_EXTRACT_COST = BUILDER
            .comment("Knowledge Points it costs to take something out of a library (Access Point, Requestor, Dispenser, lectern...). 0 = free. Default 0.")
            .defineInRange("extractCost", 0, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue LIBRARY_DISTANCE_FREE = BUILDER
            .comment("Blocks (in a straight line from the controller) a transfer can happen from at no extra cost. Default 16.")
            .defineInRange("distanceFree", 16, 0, Integer.MAX_VALUE);

    private static final ModConfigSpec.IntValue LIBRARY_DISTANCE_PERCENT = BUILDER
            .comment("Extra cost, in % of the transfer's cost, for every block beyond distanceFree. Default 0 (none).")
            .defineInRange("distancePercentPerBlock", 0, 0, 100000);

    private static final ModConfigSpec.IntValue LIBRARY_CONTAINER_COST_MULTIPLIER = BUILDER
            .comment("Insert and extract costs are this many times higher for what goes into or comes out of a storage container",
                    "joined to a library (a chest, barrel... in #bibliomania:library_containers) rather than its books. Default 4.")
            .defineInRange("containerCostMultiplier", 4, 1, 1000);

    private static final ModConfigSpec.IntValue LIBRARY_REDSTONE_INTERVAL = BUILDER
            .comment("Ticks between the timed redstone modes' actions (set with the Redstone Controller): a Storage Detector's",
                    "pulses, and a Patterned Storage Requestor or Storage Dispenser working while (un)powered. 20 ticks = 1 second. Default 40.")
            .defineInRange("redstoneInterval", 40, 1, 72000);

    // defineListAllowEmpty: a list setting that may be left empty; the last argument checks each entry
    private static final ModConfigSpec.ConfigValue<List<? extends String>> LIBRARY_FUEL = BUILDER
            .comment("What a library turns into Knowledge Points when it needs them, taken from its own storage (first entry first).",
                    "Each entry: \"<transport type>[/<fluid>]=<amount>:<KP>\", meaning <amount> of it makes <KP> points.",
                    "Examples: \"mowlib:experience=1:100\" (1 experience point -> 100 KP), \"mowlib:energy=1000:10\",",
                    "\"mowlib:fluids/minecraft:lava=100:20\". Items can't be fuel. Putting fuel into a library is always free;",
                    "with nothing left to turn into points, the library stops all paid transfers (only fuel can go in) until refuelled.")
            .defineListAllowEmpty("fuel", List.of("mowlib:experience=1:100", "mowlib:energy=1000:10"), () -> "", entry -> entry instanceof String);

    // ---- [atlas] The Atlas's map ----
    static
    {
        BUILDER.pop().push("atlas");
    }

    private static final ModConfigSpec.IntValue ATLAS_EXPLORE_RADIUS = BUILDER
            .comment("How far round the player (in blocks) a carried Atlas uncovers the map. Bigger costs the server more,",
                    "underground most (each column is searched up to 32 blocks deep). Default 64.")
            .defineInRange("exploreRadius", 64, 8, 256);

    private static final ModConfigSpec.BooleanValue ATLAS_FIRST_JOIN = BUILDER
            .comment("Give every player an Atlas the first time they join the world. Default true.")
            .define("giveOnFirstJoin", true);

    private static final ModConfigSpec.IntValue ATLAS_MAP_TILES_PER_TICK = BUILDER
            .comment("How many explored chunks the full Atlas map (right-click an Atlas at nothing) is sent per tick, nearest",
                    "first, while it's open. Lower is gentler on slow clients and connections; higher fills big maps sooner. Default 128.")
            .defineInRange("mapTilesPerTick", 128, 1, 4096);

    // ---- [death_book] The Book of Death ----
    static
    {
        BUILDER.pop().push("death_book");
    }

    private static final ModConfigSpec.BooleanValue DEATH_FREE_GRAVE = BUILDER
            .comment("true: every player who dies gets a Book of Death placed where they died, holding all their items, with a",
                    "beacon beam only they can see and a Death Compass pointing at it when they respawn. Picking it up puts",
                    "everything back where it was (the compass goes with the book; nobody gets the book itself).",
                    "false: only a player carrying a Book of Death gets one (that book is used), as before. Default true.")
            .define("freeGrave", true);

    public static final ModConfigSpec SPEC = BUILDER.pop().build();

    // The values. Before a world is loaded (e.g. a tooltip on the main menu) a server config isn't loaded and
    // get() would throw, so the default is used then.
    public static int breedingCooldown()
    {
        return get(BREEDING_COOLDOWN);
    }

    public static int dropInterval()
    {
        return get(DROP_INTERVAL);
    }

    public static int shearRegrowth()
    {
        return get(SHEAR_REGROWTH);
    }

    public static int milkCooldown()
    {
        return get(MILK_COOLDOWN);
    }

    public static int essenceKills()           { return get(ESSENCE_KILLS); }
    public static int essenceSpawnerPercent()  { return get(ESSENCE_SPAWNER_PERCENT); }
    public static int essenceSpawnInterval()   { return get(ESSENCE_SPAWN_INTERVAL); }
    public static int essenceSpawnMin()        { return get(ESSENCE_SPAWN_MIN); }
    public static int essenceSpawnMax()        { return get(ESSENCE_SPAWN_MAX); }
    public static int essenceMaxStored()       { return get(ESSENCE_MAX_STORED); }
    public static double essenceSpeedPercent() { return get(ESSENCE_SPEED_PERCENT); }
    public static int essenceMinIncrease()     { return get(ESSENCE_MIN_INCREASE); }
    public static int essenceMaxIncrease()     { return get(ESSENCE_MAX_INCREASE); }

    public static int fluidCapacity()          { return get(FLUID_CAPACITY); }
    public static int experienceCapacity()     { return get(EXPERIENCE_CAPACITY); }
    public static int experiencePullRange()    { return get(EXPERIENCE_PULL_RANGE); }
    public static int energyCapacity()         { return get(ENERGY_CAPACITY); }
    public static int energyChargeRate()       { return get(ENERGY_CHARGE_RATE); }

    public static float cropGrowChance()       { return (float) (double) get(CROP_GROW_CHANCE); }
    public static int cropInventoryInterval()  { return get(CROP_INVENTORY_INTERVAL); }
    public static float treeGrowChance()       { return (float) (double) get(TREE_GROW_CHANCE); }
    public static float treeBoneMealChance()   { return (float) (double) get(TREE_BONE_MEAL_CHANCE); }
    public static double cropBoostPercent()    { return get(CROP_BOOST_PERCENT); }

    public static double cropYieldPercent()    { return get(CROP_YIELD_PERCENT); }

    public static boolean isCropYieldItem(ItemStack stack)
    {
        return isItem(stack, get(CROP_YIELD_ITEM));
    }

    public static boolean isCropBoostItem(ItemStack stack)
    {
        return isItem(stack, get(CROP_BOOST_ITEM));
    }

    public static int villagerRestockInterval() { return get(VILLAGER_RESTOCK); }
    public static int villagerDiscountAmount()  { return get(VILLAGER_DISCOUNT_AMOUNT); }
    public static int villagerMaxDiscounts()    { return get(VILLAGER_MAX_DISCOUNTS); }
    public static int villagerMinEmeraldCost()  { return get(VILLAGER_MIN_EMERALD_COST); }
    public static double villagerRestockPercent() { return get(VILLAGER_RESTOCK_PERCENT); }

    public static boolean isVillagerDiscountItem(ItemStack stack)
    {
        return isItem(stack, get(VILLAGER_DISCOUNT_ITEM));
    }

    public static boolean isVillagerRestockItem(ItemStack stack)
    {
        return isItem(stack, get(VILLAGER_RESTOCK_ITEM));
    }

    public static int barterInterval()         { return get(BARTER_INTERVAL); }
    public static int barterMaxGold()          { return get(BARTER_MAX_GOLD); }
    public static double barterSpeedPercent()  { return get(BARTER_SPEED_PERCENT); }
    public static int barterMaxYields()        { return get(BARTER_MAX_YIELDS); }

    public static boolean isBarterSpeedItem(ItemStack stack)
    {
        return isItem(stack, get(BARTER_SPEED_ITEM));
    }

    public static boolean isBarterYieldItem(ItemStack stack)
    {
        return isItem(stack, get(BARTER_YIELD_ITEM));
    }

    public static boolean isEssenceSpeedItem(ItemStack stack)
    {
        return isItem(stack, get(ESSENCE_SPEED_ITEM));
    }

    public static boolean isEssenceSizeItem(ItemStack stack)
    {
        return isItem(stack, get(ESSENCE_SIZE_ITEM));
    }

    // Whether `stack` is the item named by `id` ("minecraft:nether_star"). tryParse gives null for a badly written id;
    // getValue gives air for an id that isn't registered, and an item stack is never air unless it's empty.
    private static boolean isItem(ItemStack stack, String id)
    {
        Identifier parsed = Identifier.tryParse(id);
        return parsed != null && !stack.isEmpty() && stack.is(BuiltInRegistries.ITEM.getValue(parsed));
    }

    public static int atlasExploreRadius()      { return get(ATLAS_EXPLORE_RADIUS); }
    public static boolean atlasOnFirstJoin()    { return get(ATLAS_FIRST_JOIN); }
    public static int atlasMapTilesPerTick()    { return get(ATLAS_MAP_TILES_PER_TICK); }
    public static boolean deathFreeGrave()      { return get(DEATH_FREE_GRAVE); }
    public static int libraryMaxMembers()       { return get(LIBRARY_MAX_MEMBERS); }
    public static int libraryLinkRange()        { return get(LIBRARY_LINK_RANGE); }
    public static CostMode libraryCostMode()    { return get(LIBRARY_COST_MODE); }
    public static int libraryInsertCost()       { return get(LIBRARY_INSERT_COST); }
    public static int libraryExtractCost()      { return get(LIBRARY_EXTRACT_COST); }
    public static int libraryDistanceFree()     { return get(LIBRARY_DISTANCE_FREE); }
    public static int libraryDistancePercent()  { return get(LIBRARY_DISTANCE_PERCENT); }
    public static List<? extends String> libraryFuel() { return get(LIBRARY_FUEL); }
    public static int libraryContainerCostMultiplier() { return get(LIBRARY_CONTAINER_COST_MULTIPLIER); }
    public static int libraryRedstoneInterval() { return get(LIBRARY_REDSTONE_INTERVAL); }

    // ConfigValue<T> is the common type of every config value: one generic method reads them all
    private static <T> T get(ModConfigSpec.ConfigValue<T> value)
    {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
