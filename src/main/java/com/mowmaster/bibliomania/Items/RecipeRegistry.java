package com.mowmaster.bibliomania.Items;

import com.mojang.serialization.MapCodec;
import com.mowmaster.bibliomania.Atlas.AtlasCopyRecipe;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.MassBook.MassBookRecipe;
import com.mowmaster.bibliomania.Blocks.VillagerBook.VillagerBookRecipe;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.function.Supplier;

// Bibliomania's recipe serializers (the "type" a recipe JSON names). Registered from the Bibliomania constructor.
// A recipe with nothing to configure (its result is worked out in code) saves as just its type: MapCodec.unit and
// StreamCodec.unit always give the same instance, like MowLib's MowLibRecipes.
public final class RecipeRegistry
{
    private RecipeRegistry() {}

    public static final DeferredRegister<RecipeSerializer<?>> SERIALIZERS =
            DeferredRegister.create(Registries.RECIPE_SERIALIZER, BibliomaniaReferences.MODID);

    // The Trader's Ledger's reset / new villager recipe (data/bibliomania/recipe/villager_book_villager.json)
    public static final Supplier<RecipeSerializer<VillagerBookRecipe>> VILLAGER_BOOK = SERIALIZERS.register("villager_book",
            () -> new RecipeSerializer<>(MapCodec.unit(VillagerBookRecipe.INSTANCE), StreamCodec.unit(VillagerBookRecipe.INSTANCE)));

    // Copying an Atlas onto a blank one (data/bibliomania/recipe/atlas_copy.json)
    public static final Supplier<RecipeSerializer<AtlasCopyRecipe>> ATLAS_COPY = SERIALIZERS.register("atlas_copy",
            () -> new RecipeSerializer<>(MapCodec.unit(AtlasCopyRecipe.INSTANCE), StreamCodec.unit(AtlasCopyRecipe.INSTANCE)));

    // A storage book + a barrel = that cover's Mass Book (data/bibliomania/recipe/mass_book.json)
    public static final Supplier<RecipeSerializer<MassBookRecipe>> MASS_BOOK = SERIALIZERS.register("mass_book",
            () -> new RecipeSerializer<>(MapCodec.unit(MassBookRecipe.INSTANCE), StreamCodec.unit(MassBookRecipe.INSTANCE)));

    // Books of Fluids standing in for buckets in any crafting grid
    public static final Supplier<RecipeSerializer<com.mowmaster.bibliomania.Blocks.CraftingBook.FluidBookCraftingRecipe>> FLUID_BOOK_CRAFTING = SERIALIZERS.register("fluid_book_crafting",
            () -> new RecipeSerializer<>(MapCodec.unit(com.mowmaster.bibliomania.Blocks.CraftingBook.FluidBookCraftingRecipe.INSTANCE),
                    StreamCodec.unit(com.mowmaster.bibliomania.Blocks.CraftingBook.FluidBookCraftingRecipe.INSTANCE)));

    public static void register(IEventBus eventBus)
    {
        SERIALIZERS.register(eventBus);
    }
}
