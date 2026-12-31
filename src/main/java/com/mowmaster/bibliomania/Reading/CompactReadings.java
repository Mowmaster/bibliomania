package com.mowmaster.bibliomania.Reading;

import com.mowmaster.bibliomania.Blocks.Crafter.StorageCrafterBlockEntity;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookItem;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Direction;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import com.mowmaster.bibliomania.Blocks.Detector.StorageDetectorBlockEntity;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.BarterBook.BarterContents;
import com.mowmaster.bibliomania.Blocks.Book.PickupableBook;
import com.mowmaster.bibliomania.Blocks.Bookcase.BookcaseBlockEntity;
import com.mowmaster.bibliomania.Blocks.CardCatalog.CardCatalogBlock;
import com.mowmaster.bibliomania.Blocks.CardCatalog.CardCatalogBlockEntity;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.bibliomania.Blocks.CropBook.CropContents;
import com.mowmaster.bibliomania.Blocks.CropBook.CropProfile;
import com.mowmaster.bibliomania.Blocks.EssenceBook.EssenceContents;
import com.mowmaster.bibliomania.Blocks.Library.LibraryControllerBlockEntity;
import com.mowmaster.bibliomania.Blocks.MassBook.MassBookItem;
import com.mowmaster.bibliomania.Blocks.MassBook.MassContents;
import com.mowmaster.bibliomania.Blocks.MobBook.MobBookContents;
import com.mowmaster.bibliomania.Blocks.StorageBook.StorageBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.VillagerBook.VillagerContents;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.compacting.CompactingContents;
import com.mowmaster.mowlib.paging.PagedContents;
import com.mowmaster.mowlib.reading.ReadingContext;
import com.mowmaster.mowlib.reading.ReadingLabel;
import com.mowmaster.mowlib.reading.ReadingRegistry;
import com.mowmaster.mowlib.registry.MowLibDataComponents;
import com.mowmaster.mowlib.transport.TransportType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SpawnEggItem;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;

// Bibliomania's entries on the small label of MowLib's reading HUD (ReadingLabel):
// - a Card Catalog always uses the label: its name, then the drawer looked at (its item's icon and name)
// - compact mode (MowLib's compact key): one row per block, worked out from the placed book as its item:
//   Bestiary: its animal and count, and a wheat that's faded while they can't be fed again yet
//   Trader's Ledger: the trade on show; Book of Barter: its gold
//   storage books (and the Breakfast Club, Builder's Book): the open page's item and count
//   Book of Essence: its essence % until complete, then its mob and how many are stored
//   Farmer's Almanac: its crop and stage; Compacting Book: its most compacted tier; Mass Book: its item and total
//   Books of Fluids / Experience / Energy: amount / capacity; Bookcase: space used; Library Controller: its blocks
//   Reading Lectern: a whole book as that book; items shown (a page, a catalog item, a type) with their amount
//   anything else: just its name (MowLib's plain label)
public final class CompactReadings
{
    private CompactReadings() {}

    public static void register()
    {
        ReadingRegistry.addLabelReader(CompactReadings::catalog);
        ReadingRegistry.addCompactReader(CompactReadings::compact);
    }

    private static ReadingLabel label(BlockState state, List<ReadingLabel.Row> rows)
    {
        return new ReadingLabel(new ItemStack(state.getBlock()), state.getBlock().getName(), rows);
    }

    // ---- Card Catalogs (always) ----

    private static @Nullable ReadingLabel catalog(ReadingContext context)
    {
        if (!(context.blockEntity() instanceof CardCatalogBlockEntity catalog) || !(context.state().getBlock() instanceof CardCatalogBlock block)) return null;
        int drawer = block.drawerAt(context.state(), context.hit());
        DrawerEntry entry = catalog.drawer(drawer);
        List<ReadingLabel.Row> rows = new ArrayList<>();
        if (entry != null && !entry.icon().isEmpty())
        {
            rows.add(ReadingLabel.Row.item(entry.icon().copyWithCount(1), entry.title().orElse(entry.icon().getHoverName())));
            // How much the library holds (counted by the catalog every 2 seconds): "In the library: 1,234" (a type
            // drawer in its own unit, "2,000 mB")
            long stock = catalog.stock(drawer);
            if (stock >= 0)
            {
                String amount = entry.kind() == DrawerEntry.Kind.TYPE && entry.transportType() != null
                        ? entry.transportType().amountText(stock) : String.format("%,d", stock);
                rows.add(ReadingLabel.Row.text(hud("catalog_stock", amount)));
            }
        }
        // Filling itself (the CopyPasta Tool, CatalogAutoFill): with new items, or new books of one type
        if (catalog.autoFills())
        {
            Component what = catalog.autoFillBook()
                    .map(id -> new ItemStack(net.minecraft.core.registries.BuiltInRegistries.ITEM.getValue(id)).getHoverName())
                    .orElse(hud("catalog_auto_fill_items"));
            rows.add(ReadingLabel.Row.text(hud("catalog_auto_fill", what)));
        }
        return label(context.state(), rows);
    }

    // ---- Compact mode ----

    private static @Nullable ReadingLabel compact(ReadingContext context)
    {
        BlockState state = context.state();
        if (context.blockEntity() instanceof BookcaseBlockEntity shelf)
        {
            float used = shelf.fullness();
            return used < 0 ? null : label(state, List.of(ReadingLabel.Row.text(hud("shelf_used", Math.round(used * 100)))));
        }
        // A Storage Detector: the face looked at, "Iron Ingot <5" (">5": while more than 5; gold: it pulses)
        if (context.blockEntity() instanceof StorageDetectorBlockEntity detector)
        {
            Direction face = context.hit().getDirection();
            ItemStack watched = detector.item(face);
            if (watched.isEmpty()) return null;
            RedstoneMode mode = detector.redstoneMode(face);
            MutableComponent count = Component.literal((mode == RedstoneMode.TOGGLED ? ">" : "<") + detector.count(face));
            if (mode == RedstoneMode.PULSED) count.withStyle(ChatFormatting.GOLD);
            return label(state, List.of(ReadingLabel.Row.item(watched, hud("compact_detector", watched.getHoverName(), count))));
        }
        // A Storage Crafter: the face looked at, "Chest x12" (how many the library can supply), "Chest ?" (its book isn't
        // in the library)
        if (context.blockEntity() instanceof StorageCrafterBlockEntity crafter)
        {
            Direction face = context.hit().getDirection();
            DrawerEntry entry = crafter.face(face);
            if (entry == null) return null;
            int count = crafter.craftable(face);
            ItemStack makes = entry.icon().copyWithCount(1);
            return label(state, List.of(ReadingLabel.Row.item(makes, hud("compact_count", makes.getHoverName(), count < 0 ? "?" : String.format("%,d", count)))));
        }
        if (context.blockEntity() instanceof LibraryControllerBlockEntity controller)
        {
            return label(state, List.of(ReadingLabel.Row.text(hud("compact_members", controller.getMemberCount()))));
        }
        if (context.blockEntity() instanceof StorageBookBlockEntity book)
        {
            TransportType<?> type = book.type();
            return label(state, List.of(ReadingLabel.Row.text(hud("compact_amount",
                    type.amountText(book.amount()), type.amountText(book.getCapacity(type))))));
        }
        // A Reading Lectern with a whole book open: that book's row (a Crafting Book's count includes the library)
        if (context.blockEntity() instanceof com.mowmaster.bibliomania.Blocks.Lectern.ReadingLecternBlockEntity lectern
                && lectern.showsWholeBook() && !lectern.getShownBook().isEmpty())
        {
            ReadingLabel.Row row = bookRow(lectern.getShownBook(), context.level().getGameTime());
            return row == null ? null : label(state, List.of(row));
        }
        // A Reading Lectern showing items (an open page, a card catalog item, a library-wide type): the item and how
        // much there is: "Iron Ingot x1,234", or for a type drawer in the type's own unit, "Water Bucket: 2,000 mB /
        // 64,000 mB" (the type comes from the book it's drawn as, which is synced; the count from shownAmount)
        if (context.blockEntity() instanceof com.mowmaster.bibliomania.Blocks.Lectern.ReadingLecternBlockEntity lectern
                && !lectern.showsWholeBook() && !lectern.getShown().isEmpty())
        {
            ItemStack shown = lectern.getShown().copyWithCount(1);
            if (lectern.showsType() && lectern.getShownBook().getItem() instanceof StorageBookItem typeBook)
            {
                TransportType<?> type = typeBook.book().type();
                return label(state, List.of(ReadingLabel.Row.item(shown, hud("compact_amount_of", shown.getHoverName(),
                        type.amountText(lectern.getShownAmount()), type.amountText(lectern.getShownCapacity())))));
            }
            return label(state, List.of(ReadingLabel.Row.item(shown, hud("compact_count", shown.getHoverName(),
                    String.format("%,d", lectern.getShownAmount())))));
        }
        if (context.blockEntity() instanceof PickupableBook placed)
        {
            ReadingLabel.Row row = bookRow(placed.toItem(), context.level().getGameTime());
            return row == null ? null : label(state, List.of(row));
        }
        return null;
    }

    // One row for a book, from its item's data, or null (then just its name)
    public static @Nullable ReadingLabel.Row bookRow(ItemStack book, long now)
    {
        MobBookContents mobs = book.get(DataComponentRegistry.MOB_CONTENTS.get());
        if (mobs != null && mobs.type().isPresent())
        {
            EntityType<?> type = mobs.type().get();
            return ReadingLabel.Row.item(egg(type), hud("compact_count", type.getDescription(), mobs.total()))
                    .withAfter(new ItemStack(Items.WHEAT), mobs.onCooldown(now));
        }
        EssenceContents essence = book.get(DataComponentRegistry.ESSENCE_CONTENTS.get());
        if (essence != null && essence.isSet())
        {
            EntityType<?> type = essence.type().get();
            return ReadingLabel.Row.item(egg(type), essence.complete()
                    ? hud("compact_count", type.getDescription(), essence.stored())
                    : hud("compact_essence", essence.percent()));
        }
        VillagerContents villager = book.get(DataComponentRegistry.VILLAGER_CONTENTS.get());
        if (villager != null)
        {
            MerchantOffer offer = villager.currentOffer();
            if (offer == null) return null;
            ItemStack cost = offer.getCostA(), result = offer.getResult();
            return ReadingLabel.Row.item(result.copyWithCount(1), hud("drawer_trade_line", cost.getCount(), cost.getHoverName(),
                    result.getCount(), result.getHoverName()));
        }
        BarterContents barter = book.get(DataComponentRegistry.BARTER_CONTENTS.get());
        if (barter != null) return ReadingLabel.Row.item(new ItemStack(Items.GOLD_INGOT), hud("compact_gold", barter.gold()));
        CropContents crop = book.get(DataComponentRegistry.CROP_CONTENTS.get());
        if (crop != null)
        {
            CropProfile profile = crop.profile();
            if (profile == null || crop.seed().isEmpty()) return null;
            ItemStack seed = new ItemStack(crop.seed().get());
            return ReadingLabel.Row.item(seed, hud("compact_stage", seed.getHoverName(), crop.stage() + 1, profile.stages().size()));
        }
        CompactingContents compacting = book.get(MowLibDataComponents.COMPACTING_CONTENTS.get());
        if (compacting != null && compacting.isSet())
        {
            int top = compacting.size() - 1;
            ItemStack shown = compacting.stack(top, 1);
            return ReadingLabel.Row.item(shown, hud("compact_count", shown.getHoverName(), compacting.amount(top)));
        }
        // A Crafting Book: what it makes and how many times it can
        com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingContents crafting = book.get(DataComponentRegistry.CRAFTING_CONTENTS.get());
        if (crafting != null)
        {
            ItemStack makes = crafting.resultStack();
            if (makes.isEmpty()) return null;
            return ReadingLabel.Row.item(makes.copyWithCount(1), hud("compact_count", makes.getHoverName(), crafting.craftableItems()));
        }
        MassContents mass = book.get(DataComponentRegistry.MASS_CONTENTS.get());
        if (mass != null && book.getItem() instanceof MassBookItem massItem)
        {
            if (mass.isEmpty()) return null;
            ItemStack shown = mass.shown();
            return ReadingLabel.Row.item(shown, hud("compact_amount_of", new ItemStack(shown.getItem()).getHoverName(),
                    String.format("%,d", mass.total()), String.format("%,d", massItem.capacity(book))));
        }
        PagedContents pages = book.get(MowLibDataComponents.PAGED_CONTENTS.get());
        if (pages != null)
        {
            int page = pages.selectedPage();
            ResourceStack<ItemResource> stack = pages.stack(page);
            if (stack.isEmpty()) return ReadingLabel.Row.text(hud("compact_page_empty", page + 1, pages.pages()));
            ItemStack shown = stack.resource().toStack(1);
            return ReadingLabel.Row.item(shown, hud("compact_page", page + 1, pages.pages(), shown.getHoverName(), stack.amount()));
        }
        return null;
    }

    // The mob's spawn egg (26.1+: byId gives an Optional holder of the egg), or nothing
    private static ItemStack egg(EntityType<?> type)
    {
        return SpawnEggItem.byId(type).map(ItemStack::new).orElse(ItemStack.EMPTY);
    }

    private static MutableComponent hud(String key, Object... args)
    {
        return Component.translatable("hud." + BibliomaniaReferences.MODID + "." + key, args);
    }
}
