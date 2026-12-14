package com.mowmaster.bibliomania.Blocks.MassBook;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Bookcase.ShelvedBook;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.filter.HeldFilters;
import com.mowmaster.mowlib.keys.IKeyPlaceable;
import com.mowmaster.mowlib.paging.IPageable;
import com.mowmaster.mowlib.storage.IInventoryUsable;
import com.mowmaster.mowlib.storage.InventoryClick;
import com.mowmaster.mowlib.storage.InventoryClicks;
import com.mowmaster.mowlib.transport.TransportType;
import com.mowmaster.mowlib.transport.TransportTypes;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.Resource;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.function.Consumer;

// A Mass Book as an item: its contents in bibliomania:mass_contents (MassContents). One per stack.
// - In inventories, bundle-style (MowLib IInventoryUsable): right-click items onto it to store them, right-click it
//   with an empty cursor (or onto an empty slot) to take a stack of the selected variant out.
// - Scrolling over it, or the page keys, select a variant (MowLib IPageable).
// - On a Bookcase its variants are the bookcase's (and the library's) item storage (MassShelfHandler).
public class MassBookItem extends BlockItem implements ShelvedBook, IPageable, IKeyPlaceable, IInventoryUsable
{
    public MassBookItem(Block block, Properties properties)
    {
        super(block, properties);
    }

    public static MassContents contents(ItemStack stack)
    {
        MassContents contents = stack.get(DataComponentRegistry.MASS_CONTENTS.get());
        return contents == null ? MassContents.EMPTY : contents;
    }

    public static void setContents(ItemStack stack, MassContents contents)
    {
        stack.set(DataComponentRegistry.MASS_CONTENTS.get(), contents);
    }

    public int baseCapacity()
    {
        return getBlock() instanceof MassBookBlock book ? book.baseCapacity() : 0;
    }

    public int capacity(ItemStack stack)
    {
        return MassContents.capacity(baseCapacity(), contents(stack).tier());
    }

    // Whether this book takes the item: its own kind, not a book, and what its filter allows
    public boolean accepts(ItemStack self, ItemResource resource)
    {
        return MassBookBlock.storable(resource) && contents(self).sameKind(resource) && HeldFilters.holderAllows(self, resource);
    }

    // As much of `stack` as fits goes into `self` (the stack shrinks). Returns how many went in.
    public int insert(ItemStack self, ItemStack stack)
    {
        ItemResource resource = ItemResource.of(stack);
        if (stack.isEmpty() || !accepts(self, resource)) return 0;
        MassContents.Inserted result = contents(self).insert(resource, stack.getCount(), capacity(self));
        if (result.count() <= 0) return 0;
        setContents(self, result.contents());
        stack.shrink(result.count());
        return result.count();
    }

    // ---- Filters: right-click the air with the book in the main hand (as BookItem) ----
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        if (hand != InteractionHand.MAIN_HAND) return InteractionResult.PASS;
        InteractionResult result = HeldFilters.useOnHeld(level, player, hand, true);
        if (result != null) return result;
        return super.use(level, player, hand);
    }

    // ---- On a Bookcase ----

    @Override
    @SuppressWarnings("unchecked") // R is ItemResource whenever type is the items type
    public <R extends Resource> @Nullable ResourceHandler<R> shelfHandler(TransportType<R> type, ItemAccess access)
    {
        if (type != TransportTypes.ITEMS.get()) return null;
        return (ResourceHandler<R>) new MassShelfHandler(access, this);
    }

    @Override
    public float shelfFullness(ItemStack book)
    {
        return contents(book).fullness(capacity(book));
    }

    // ---- Pages: the variants ----

    @Override
    public int getPageCount(ItemStack stack)
    {
        return Math.max(1, contents(stack).filled().size());
    }

    @Override
    public int getPage(ItemStack stack)
    {
        return contents(stack).selected();
    }

    @Override
    public void setPage(ItemStack stack, int page)
    {
        MassContents contents = contents(stack);
        if (!contents.isEmpty()) setContents(stack, contents.withSelected(page));
    }

    // ---- Inventory clicks (MowLib InventoryClicks: bundle-style, right-click only) ----

    @Override
    public boolean usedWith(ItemStack self, ItemStack other, ClickAction action, Player player, InventoryClick click)
    {
        if (action != ClickAction.SECONDARY) return false;
        if (!other.isEmpty())
        {
            ItemResource resource = ItemResource.of(other);
            if (!accepts(self, resource))
            {
                InventoryClicks.playFail(player);
                return true;
            }
            MassContents.Inserted fits = contents(self).insert(resource, other.getCount(), capacity(self));
            if (fits.count() <= 0)
            {
                InventoryClicks.playFail(player);
                return true;
            }
            ItemStack taken = click.take(other, fits.count(), player);
            if (taken.isEmpty()) return true;
            setContents(self, contents(self).insert(resource, taken.getCount(), capacity(self)).contents());
            InventoryClicks.playInsert(player);
            return true;
        }
        MassContents contents = contents(self);
        MassContents.Extracted out = contents.extract(contents.selectedIndex(), Integer.MAX_VALUE);
        if (out.stack().isEmpty()) return false;
        ItemStack left = click.putTaken(out.stack(), player);
        int moved = out.stack().getCount() - left.getCount();
        if (moved <= 0) return true;
        setContents(self, contents.extract(contents.selectedIndex(), moved).contents());
        InventoryClicks.playRemove(player);
        return true;
    }

    @Override
    public boolean usedOnEmptySlots(ItemStack self)
    {
        return true;
    }

    @Override
    public boolean overrideStackedOnOther(ItemStack self, Slot slot, ClickAction action, Player player)
    {
        return InventoryClicks.stackedOnOther(this, self, slot, action, player);
    }

    @Override
    public boolean overrideOtherStackedOnMe(ItemStack self, ItemStack other, Slot slot, ClickAction action,
                                            Player player, SlotAccess carried)
    {
        return InventoryClicks.otherStackedOnMe(this, self, other, slot, action, player, carried);
    }

    // ---- Tooltip ----
    // "Holds: Iron Sword (3 kinds)", "Selected: Iron Sword x412", "1,236 / 6,912 (x2.5)", or "Empty: takes any one item"
    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, tooltip, flag);
        for (Component line : lines(stack)) tooltip.accept(line);
    }

    // The tooltip's lines (also the reading HUD's, through the tooltip)
    public List<Component> lines(ItemStack stack)
    {
        MassContents contents = contents(stack);
        int capacity = capacity(stack);
        List<Component> lines = new java.util.ArrayList<>();
        ItemStack filter = HeldFilters.get(stack);
        if (!filter.isEmpty()) lines.add(text("book_filter", filter.getHoverName()).withStyle(ChatFormatting.GRAY));
        if (contents.isEmpty())
        {
            lines.add(tip("mass_empty").withStyle(ChatFormatting.GRAY));
        }
        else
        {
            int kinds = contents.filled().size();
            ItemStack shown = contents.shown();
            lines.add(tip("mass_holds", new ItemStack(shown.getItem()).getHoverName(), kinds).withStyle(ChatFormatting.GRAY));
            if (kinds > 1 || !ItemResource.of(shown).isComponentsPatchEmpty())
            {
                lines.add(tip("mass_selected", shown.getHoverName(), String.format("%,d", contents.amount(contents.selectedIndex())))
                        .withStyle(ChatFormatting.WHITE));
            }
        }
        lines.add(tip("mass_amount", String.format("%,d", contents.total()), String.format("%,d", capacity),
                MassContents.multiplierText(contents.tier())).withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private static net.minecraft.network.chat.MutableComponent tip(String key, Object... args)
    {
        return Component.translatable("tooltip." + BibliomaniaReferences.MODID + "." + key, args);
    }

    private static net.minecraft.network.chat.MutableComponent text(String key, Object... args)
    {
        return Component.translatable("hud." + BibliomaniaReferences.MODID + "." + key, args);
    }
}
