package com.mowmaster.bibliomania.Blocks.Dispensing;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookMilking;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.dispenser.BlockSource;
import net.minecraft.core.dispenser.DefaultDispenseItemBehavior;
import net.minecraft.core.dispenser.DispenseItemBehavior;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileItem;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.TagsUpdatedEvent;
import net.neoforged.neoforge.registries.datamaps.DataMapsUpdatedEvent;
import net.minecraft.core.registries.Registries;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

// Gives dispensers the book jobs (BookToolUse): every sword, axe, hoe and shears (by their tags), and every empty
// container a mob can be milked into (MobBookMilking's data map: buckets, bowls...), get a dispenser behaviour that
// first looks for a Bestiary, Book of Essence or Farmer's Almanac in front, and otherwise does just what the item did
// before (its own behaviour: a bucket picks up fluid, shears shear a sheep; or, with none, being thrown out). The
// Storage Dispenser asks the same registry (DispenserBlock#getDispenseMethod), so it gets the jobs too.
// Done when a world's data has loaded (TagsUpdatedEvent.ServerDataLoad: tags and item components are only there from
// then on; DataMapsUpdatedEvent for the milkings data map), again on /reload for anything newly tagged; an item already
// wrapped isn't wrapped twice. (Not in common setup: item components aren't bound yet then, and asking throws.)
// Items whose old behaviour depends on what they are (worn items, spawn eggs, projectiles) are left alone. Another mod
// registering a behaviour for one of these items afterwards replaces ours for that item.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID)
public final class BookToolDispensing
{
    private BookToolDispensing() {}

    @SubscribeEvent
    public static void onServerDataLoad(TagsUpdatedEvent.ServerDataLoad event)
    {
        wrapAll();
    }

    // Data maps may finish loading after the tags: the milking containers are looked at again then (server side)
    @SubscribeEvent
    public static void onDataMapsUpdated(DataMapsUpdatedEvent event)
    {
        if (event.getCause() == DataMapsUpdatedEvent.UpdateCause.SERVER_RELOAD) event.ifRegistry(Registries.ENTITY_TYPE, registry -> wrapAll());
    }

    private static void wrapAll()
    {
        Set<Item> containers = milkingContainers();
        for (Item item : BuiltInRegistries.ITEM)
        {
            if (!wanted(item, containers)) continue;
            // DISPENSER_REGISTRY: the item -> behaviour map behind registerBehavior (an IdentityHashMap: null if none)
            DispenseItemBehavior before = DispenserBlock.DISPENSER_REGISTRY.get(item);
            if (before instanceof Behaviour) continue;
            if (before == null && !thrownByDefault(item)) continue;
            DispenserBlock.registerBehavior(item, new Behaviour(before != null ? before : new DefaultDispenseItemBehavior()));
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

    // With no behaviour registered, a dispenser throws an item out, unless it's worn (put on), a spawn egg or a
    // projectile (shot): those keep their own behaviour, which can't be wrapped
    private static boolean thrownByDefault(Item item)
    {
        ItemStack stack = new ItemStack(item);
        return !stack.has(DataComponents.EQUIPPABLE) && !stack.has(DataComponents.ENTITY_DATA) && !(item instanceof ProjectileItem);
    }

    // A record: before is the behaviour the item had (what it does when there's no book in front)
    private record Behaviour(DispenseItemBehavior before) implements DispenseItemBehavior
    {
        @Override
        public ItemStack dispense(BlockSource source, ItemStack stack)
        {
            BookToolUse.Result result = BookToolUse.use(source, stack);
            if (result == null) return before.dispense(source, stack);
            // The dispenser's own click: the working one, or the failing one
            source.level().levelEvent(result.worked() ? LevelEvent.SOUND_DISPENSER_DISPENSE : LevelEvent.SOUND_DISPENSER_FAIL, source.pos(), 0);
            return result.left();
        }
    }
}
