package com.mowmaster.bibliomania.Blocks.CraftingBook;

import net.minecraft.resources.Identifier;
import com.mowmaster.mowlib.items.filters.TagGetterItem;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Bookcase.ShelvedBook;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import com.mowmaster.mowlib.keys.IKeyPlaceable;
import com.mowmaster.mowlib.paging.IPageable;
import com.mowmaster.mowlib.paging.PagedContentsTooltip;
import com.mowmaster.mowlib.reading.ReadingPaper;
import com.mowmaster.mowlib.storage.IInventoryUsable;
import com.mowmaster.mowlib.storage.InventoryClick;
import com.mowmaster.mowlib.storage.InventoryClicks;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.SlotAccess;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickAction;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.ResourceStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

// The Crafting Book as an item: a 3x3 crafting grid that holds up to a stack in each slot (CraftingContents, in
// bibliomania:crafting_contents). One per stack.
// - In inventories, bundle-style (MowLib IInventoryUsable): right-click an item onto it to put it in the selected slot;
//   right-click it with an empty cursor (or onto an empty slot) to take the selected slot's items out.
// - Scrolling over it, or the page keys, select a slot (MowLib IPageable: the slots are its pages).
// - Tooltip and reading HUD: the grid as 3 x 3 slots (MowLib's page grid, 3 columns), and what it makes.
// It crafts when placed (CraftingBookBlock) or open on a Reading Lectern (LecternActions).
public class CraftingBookItem extends BlockItem implements ShelvedBook, IPageable, IKeyPlaceable, IInventoryUsable
{
    public CraftingBookItem(Block block, Properties properties)
    {
        super(block, properties);
    }

    public static CraftingContents contents(ItemStack stack)
    {
        CraftingContents contents = stack.get(DataComponentRegistry.CRAFTING_CONTENTS.get());
        return contents == null ? CraftingContents.EMPTY : contents;
    }

    // Saves the contents; on the server the result is worked out again first (clients keep the last one they got,
    // until the server's copy of the stack arrives)
    public static void setContents(ItemStack stack, CraftingContents contents, @Nullable Level level)
    {
        CraftingContents saved = level instanceof ServerLevel serverLevel ? CraftingBookCrafting.refresh(serverLevel, contents) : contents;
        stack.set(DataComponentRegistry.CRAFTING_CONTENTS.get(), saved);
    }

    // ---- Pages: the 9 slots ----

    @Override public int getPageCount(ItemStack stack) { return CraftingContents.SIZE; }
    @Override public int getPage(ItemStack stack) { return contents(stack).selected(); }

    @Override
    public void setPage(ItemStack stack, int page)
    {
        // Only the selection changes: the result stays right, so no refresh is needed
        stack.set(DataComponentRegistry.CRAFTING_CONTENTS.get(), contents(stack).withSelected(page));
    }

    // "Slot 5: 12 Oak Planks" over the hotbar when the slot changes in the hand
    @Override
    public @Nullable Component describePage(ItemStack stack, int page)
    {
        return slotLine(contents(stack), page);
    }

    // ---- Inventory clicks (MowLib InventoryClicks: bundle-style, right-click only) ----

    @Override
    public boolean usedWith(ItemStack self, ItemStack other, ClickAction action, Player player, InventoryClick click)
    {
        if (action != ClickAction.SECONDARY) return false;
        CraftingContents contents = contents(self);
        int slot = contents.selected();
        // MowLib's Tag Getter: the selected slot stands for its tag (not while the slot holds items: take them out first)
        if (other.getItem() instanceof TagGetterItem)
        {
            CraftingContents tagged = contents.amount(slot) > 0 ? null : withTagFrom(contents, slot, other);
            if (tagged == null) InventoryClicks.playFail(player);
            else
            {
                setContents(self, tagged, player.level());
                InventoryClicks.playInsert(player);
            }
            return true;
        }
        if (!other.isEmpty())
        {
            ItemResource resource = ItemResource.of(other);
            CraftingContents.Inserted fits = contents.insert(slot, resource, other.getCount());
            if (fits.count() <= 0)
            {
                InventoryClicks.playFail(player);
                return true;
            }
            ItemStack taken = click.take(other, fits.count(), player);
            if (taken.isEmpty()) return true;
            setContents(self, contents.insert(slot, resource, taken.getCount()).contents(), player.level());
            InventoryClicks.playInsert(player);
            return true;
        }
        CraftingContents.Extracted out = contents.extract(slot, Integer.MAX_VALUE);
        if (out.stack().isEmpty()) return false;
        ItemStack left = click.putTaken(out.stack(), player);
        int moved = out.stack().getCount() - left.getCount();
        if (moved <= 0) return true;
        setContents(self, contents.extract(slot, moved).contents(), player.level());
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

    // ---- Tooltip: the grid (MowLib's page grid, 3 to a row) and what it makes ----

    @Override
    public Optional<TooltipComponent> getTooltipImage(ItemStack stack)
    {
        CraftingContents contents = contents(stack);
        if (contents.isEmpty()) return Optional.empty();
        return Optional.of(new PagedContentsTooltip(contents.asPages(), 64, 3));
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, tooltip, flag);
        for (Component line : lines(stack)) tooltip.accept(line);
    }

    // MowLib's Tag Getter on a slot: the slot stands for the getter's selected item tag from now on (a tag with no items
    // in it, a block tag, won't do); a getter with no tag selected turns a tag slot back into an empty one. Returns the
    // changed contents, or null if it changes nothing. A slot made a tag slot loses its items: the caller takes them out
    // (and gives them back) first.
    public static @Nullable CraftingContents withTagFrom(CraftingContents contents, int slot, ItemStack getter)
    {
        Optional<Identifier> tag = TagGetterItem.selectedTag(getter);
        if (tag.isPresent() && !CraftingContents.firstOf(tag.get()).isEmpty()) return contents.withTag(slot, tag.get());
        if (contents.isTag(slot)) return contents.withTag(slot, null);
        return null;
    }

    // "Makes: 4 Oak Planks (48 can be made)" or "Empty: put a recipe in it"
    public static List<Component> lines(ItemStack stack)
    {
        CraftingContents contents = contents(stack);
        List<Component> lines = new ArrayList<>();
        if (contents.isEmpty())
        {
            lines.add(tip("crafting_empty").withStyle(ChatFormatting.GRAY));
            return lines;
        }
        ItemStack result = contents.resultStack();
        if (result.isEmpty()) lines.add(tip("crafting_no_recipe").withStyle(ChatFormatting.GRAY));
        else lines.add(tip("crafting_makes", result.getCount(), result.getHoverName(), contents.craftableItems()).withStyle(ChatFormatting.WHITE));
        // More than one recipe makes something from this grid: picked on the placed book
        if (contents.hasRecipeChoice()) lines.add(tip("crafting_recipes", contents.recipes()).withStyle(ChatFormatting.GOLD));
        // Tag slots: "Slot 2: any #minecraft:planks"
        for (CraftingContents.TagSlot tag : contents.tags()) lines.add(slotLine(contents, tag.slot()).copy().withStyle(ChatFormatting.GRAY));
        return lines;
    }

    // "Slot 5: 12 Oak Planks" or "Slot 5: Empty"
    public static Component slotLine(CraftingContents contents, int slot)
    {
        Optional<Identifier> tag = contents.tag(slot);
        if (tag.isPresent()) return tip("crafting_slot_tag", slot + 1, "#" + tag.get());
        ResourceStack<ItemResource> stack = contents.slot(slot);
        if (stack.isEmpty()) return tip("crafting_slot_empty", slot + 1);
        return tip("crafting_slot", slot + 1, stack.amount(), stack.resource().toStack(1).getHoverName());
    }

    // ---- Reading HUD: its lines, then the grid 3 to a row ----

    @Override
    public @Nullable ReadingPaper read(ItemStack stack, Level level, Player player)
    {
        List<Component> lines = new ArrayList<>();
        lines.add(stack.getHoverName());
        lines.addAll(lines(stack));
        CraftingContents contents = contents(stack);
        lines.add(slotLine(contents, contents.selected()));
        return ReadingPaper.withPages(lines, contents.asPages(), 3);
    }

    private static MutableComponent tip(String key, Object... args)
    {
        return Component.translatable("tooltip." + BibliomaniaReferences.MODID + "." + key, args);
    }
}
