package com.mowmaster.bibliomania.Blocks.Dispensing;

import net.minecraft.core.BlockPos;
import com.mowmaster.bibliomania.Blocks.Book.BookSounds;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookMilking;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.dispenser.EquipmentDispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.DefaultDataComponentsBoundEvent;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Gives dispensers the book jobs (BookToolUse): every sword, axe, hoe and shears (by their tags), and every empty
// container a mob can be milked into (MobBookMilking's data map: buckets, bowls...), get a dispenser behaviour that
// first looks for a Bestiary, Book of Essence or Farmer's Almanac in front, and otherwise does just what the item did
// before (its own behaviour: a bucket picks up fluid, shears shear a sheep; with none, what vanilla does then: put a
// worn item on whoever's in front, throw anything else out). The Storage Dispenser asks the same registry
// (DispenserBlock#getDispenseMethod), so it gets the jobs too.
// Done on DefaultDataComponentsBoundEvent: a world's data loads in steps (tags, then NeoForge's data maps, then each
// item's default components), and this event comes after the last, so everything can be asked about. It comes again on
// /reload (for anything newly tagged); an item already wrapped isn't wrapped twice. Not any earlier: asking an item
// for its components (or making an ItemStack of it) before they're bound throws "Components not bound yet".
// Left alone: items vanilla picks a behaviour for by kind (spawn eggs; 26.3's sulfur cubes swallowing blocks). Another
// mod registering a behaviour for one of these items afterwards replaces ours for that item.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class BookToolDispensing
{
    private BookToolDispensing() {}

    // What vanilla does with an item nothing is registered for (and not worn): throw it out
    private static final DispenseItemBehavior THROW = new DefaultDispenseItemBehavior();
    // 26.3: blocks a sulfur cube swallows, dispensed into one. By id, so it compiles on 26.1 too (no such tag there:
    // nothing is in it)
    private static final TagKey<Item> SULFUR_CUBE_SWALLOWABLE = TagKey.create(Registries.ITEM, Identifier.withDefaultNamespace("sulfur_cube_swallowable"));

    @SubscribeEvent
    public static void onComponentsBound(DefaultDataComponentsBoundEvent event)
    {
        // SERVER_DATA_LOAD: a world (or /reload) on the server side; the other cause is a client getting a server's data
        if (event.getUpdateCause() != DefaultDataComponentsBoundEvent.UpdateCause.SERVER_DATA_LOAD) return;
        Set<Item> containers = milkingContainers();
        for (Item item : BuiltInRegistries.ITEM)
        {
            if (!wanted(item, containers)) continue;
            // DISPENSER_REGISTRY: the item -> behaviour map behind registerBehavior (an IdentityHashMap: null if none)
            DispenseItemBehavior before = DispenserBlock.DISPENSER_REGISTRY.get(item);
            if (before instanceof Behaviour) continue;
            if (before == null && pickedByKind(item)) continue;
            DispenserBlock.registerBehavior(item, new Behaviour(before));
        }
    }

    // Swords, axes, hoes and shears, and the containers mobs are milked into
    private static boolean wanted(Item item, Set<Item> containers)
    {
        if (containers.contains(item)) return true;
        // wrapAsHolder: the item's registry entry, which knows its tags
        Holder<Item> holder = BuiltInRegistries.ITEM.wrapAsHolder(item);
        return holder.is(ItemTags.SWORDS) || holder.is(ItemTags.AXES) || holder.is(ItemTags.HOES) || holder.is(Tags.Items.TOOLS_SHEAR);
    }

    // Every empty container in the milkings data map, for any mob (with the vanilla ones always in)
    private static Set<Item> milkingContainers()
    {
        Set<Item> containers = new HashSet<>(List.of(Items.BUCKET, Items.BOWL, Items.GLASS_BOTTLE));
        for (EntityType<?> type : BuiltInRegistries.ENTITY_TYPE)
        {
            List<MobBookMilking.Milking> milkings = BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(type).getData(MobBookMilking.MILKINGS);
            if (milkings != null) for (MobBookMilking.Milking milking : milkings) containers.add(milking.input().value());
        }
        return containers;
    }

    // Items with no behaviour registered that vanilla's dispenser still treats specially (DispenserBlock's private
    // getDefaultDispenseMethod): spawn eggs hatch, sulfur cubes swallow. Left to vanilla.
    private static boolean pickedByKind(Item item)
    {
        return item instanceof SpawnEggItem || BuiltInRegistries.ITEM.wrapAsHolder(item).is(SULFUR_CUBE_SWALLOWABLE);
    }

    // A record: before is the behaviour the item had registered, or null if none (what it does with no book in front)
    private record Behaviour(@Nullable DispenseItemBehavior before) implements DispenseItemBehavior
    {
        @Override
        public ItemStack dispense(BlockSource source, ItemStack stack)
        {
            // Wool under the book (or the lectern showing it) in front: the job is quiet, the dispenser's click too
            BlockPos front = source.pos().relative(source.state().getValue(DispenserBlock.FACING));
            boolean quiet = BookSounds.woolUnder(source.level(), front);
            BookToolUse.Result result = BookSounds.quietly(quiet, () -> BookToolUse.use(source, stack));
            if (result == null) return fallback(stack).dispense(source, stack);
            // The dispenser's own click: the working one, or the failing one
            if (!quiet) source.level().levelEvent(result.worked() ? LevelEvent.SOUND_DISPENSER_DISPENSE : LevelEvent.SOUND_DISPENSER_FAIL, source.pos(), 0);
            return result.left();
        }

        // As vanilla: the registered behaviour, else worn items go on whoever's in front, and the rest are thrown
        // (asked per stack at dispense time, when components are long bound)
        private DispenseItemBehavior fallback(ItemStack stack)
        {
            if (before != null) return before;
            return stack.has(DataComponents.EQUIPPABLE) ? EquipmentDispenseItemBehavior.INSTANCE : THROW;
        }
    }
}
