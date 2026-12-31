package com.mowmaster.bibliomania.Items;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.CardCatalog.CardCatalogBlock;
import com.mowmaster.bibliomania.Blocks.CardCatalog.CardCatalogBlockEntity;
import com.mowmaster.bibliomania.Blocks.CardCatalog.CatalogAutoFill;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.mowlib.keys.IActivatable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;
import java.util.function.Consumer;

// The CopyPasta Tool (a knife, two sheets of paper and a slime ball): moves Card Catalog drawers about.
// - Copy / Paste (as it's made): right-click a set drawer while nothing's copied: it's copied onto the tool. Right-click
//   any drawer while holding a copy: it's pasted there (replacing what the drawer showed); the copy stays, to paste again.
// - Cut / Paste (MowLib's activation key, V by default, switches; mowlib:activated): right-click a set drawer while
//   nothing's held: it's cut out (the drawer is emptied). Right-click an empty drawer: pasted there, and the tool is
//   empty again. Right-click a set drawer: the two swap (that drawer's entry is on the tool now).
// - Sneak + right-click a catalog: it starts filling itself (CatalogAutoFill: items new to the library get its first
//   empty drawer); with a book that isn't a storage book in the offhand, new books of that type instead. Again: stops.
// - Sneak + right-click the air: the copy is forgotten.
// The copied drawer is the bibliomania:clipboard component (a DrawerEntry, so a book drawer still finds its book). Its use
// goes before the catalog's own right-click (LibraryToolEvents). A sealed catalog (Librarian's Seal) can still be copied
// from, but not cut, pasted on or switched. It shimmers while it holds a copy; cut mode has its own look.
public class CopyPastaToolItem extends Item implements IActivatable
{
    private static final String MESSAGE = "message." + BibliomaniaReferences.MODID + ".copypasta.";
    private static final String CATALOG = "message." + BibliomaniaReferences.MODID + ".catalog.";

    public CopyPastaToolItem(Properties properties)
    {
        super(properties);
    }

    // Cut mode (else copy)
    public static boolean cutting(ItemStack stack)
    {
        return IActivatable.isActive(stack);
    }

    public static @Nullable DrawerEntry clipboard(ItemStack stack)
    {
        return stack.get(DataComponentRegistry.CLIPBOARD.get());
    }

    // A drawer's name for messages: its title, or its icon's name
    private static Component name(DrawerEntry entry)
    {
        return entry.title().orElse(entry.icon().getHoverName());
    }

    @Override
    public InteractionResult useOn(UseOnContext context)
    {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockState state = level.getBlockState(pos);
        Player player = context.getPlayer();
        if (player == null || !(state.getBlock() instanceof CardCatalogBlock block) || !(level.getBlockEntity(pos) instanceof CardCatalogBlockEntity catalog))
        {
            return InteractionResult.PASS;
        }
        if (!(level instanceof ServerLevel serverLevel)) return InteractionResult.SUCCESS;
        if (player.isShiftKeyDown())
        {
            toggleAutoFill(serverLevel, pos, catalog, player);
            return InteractionResult.SUCCESS;
        }
        // The drawer clicked: UseOnContext keeps its hit result to itself, so it's made again from what it does tell
        BlockHitResult hit = new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos, context.isInside());
        int drawer = block.drawerAt(state, hit);
        if (drawer < 0) return InteractionResult.PASS;
        ItemStack tool = context.getItemInHand();
        DrawerEntry held = clipboard(tool);
        DrawerEntry there = catalog.drawer(drawer);
        boolean cut = cutting(tool);
        // Nothing held: copy (or cut) the drawer
        if (held == null)
        {
            if (there == null)
            {
                player.sendOverlayMessage(Component.translatable(MESSAGE + "nothing_to_copy"));
                return InteractionResult.SUCCESS;
            }
            if (cut && catalog.isLocked()) return locked(player);
            tool.set(DataComponentRegistry.CLIPBOARD.get(), there);
            if (cut)
            {
                CardCatalogBlock.closeIfOpen(serverLevel, pos, drawer);
                catalog.setDrawer(drawer, null);
            }
            level.playSound(null, pos, cut ? SoundEvents.SHEEP_SHEAR : SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.8f, 1.2f);
            player.sendOverlayMessage(Component.translatable(MESSAGE + (cut ? "cut" : "copied"), name(there)));
            return InteractionResult.SUCCESS;
        }
        // Holding one: paste it here
        if (catalog.isLocked()) return locked(player);
        CardCatalogBlock.closeIfOpen(serverLevel, pos, drawer);
        catalog.setDrawer(drawer, held);
        if (cut)
        {
            // Cut mode moves: an empty drawer leaves the tool empty, a set one swaps onto it
            if (there == null) tool.remove(DataComponentRegistry.CLIPBOARD.get());
            else tool.set(DataComponentRegistry.CLIPBOARD.get(), there);
        }
        level.playSound(null, pos, SoundEvents.BOOK_PUT, SoundSource.BLOCKS, 1f, 1f);
        player.sendOverlayMessage(cut && there != null ? Component.translatable(MESSAGE + "swapped", name(held), name(there))
                : Component.translatable(MESSAGE + "pasted", name(held)));
        return InteractionResult.SUCCESS;
    }

    // Sneak + right-click the air: forget the copy
    @Override
    public InteractionResult use(Level level, Player player, InteractionHand hand)
    {
        ItemStack tool = player.getItemInHand(hand);
        if (!player.isShiftKeyDown() || clipboard(tool) == null) return InteractionResult.PASS;
        if (!level.isClientSide())
        {
            tool.remove(DataComponentRegistry.CLIPBOARD.get());
            player.sendOverlayMessage(Component.translatable(MESSAGE + "forgot"));
        }
        return InteractionResult.SUCCESS;
    }

    // Sneak + right-click a catalog: it fills itself (with new items, or new books of the offhand book's type), or stops
    private static void toggleAutoFill(ServerLevel level, BlockPos pos, CardCatalogBlockEntity catalog, Player player)
    {
        if (catalog.isLocked())
        {
            locked(player);
            return;
        }
        if (catalog.autoFills())
        {
            catalog.setAutoFill(false, Optional.empty());
            level.playSound(null, pos, SoundEvents.BARREL_CLOSE, SoundSource.BLOCKS, 0.6f, 1.2f);
            player.sendOverlayMessage(Component.translatable(CATALOG + "auto_fill_off"));
            return;
        }
        Optional<Identifier> book = CatalogAutoFill.bookType(player.getOffhandItem());
        catalog.setAutoFill(true, book);
        level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.6f, 1.2f);
        player.sendOverlayMessage(book.isPresent()
                ? Component.translatable(CATALOG + "auto_fill_books", new ItemStack(BuiltInRegistries.ITEM.getValue(book.get())).getHoverName())
                : Component.translatable(CATALOG + "auto_fill_items"));
    }

    private static InteractionResult locked(Player player)
    {
        player.sendOverlayMessage(Component.translatable("message." + BibliomaniaReferences.MODID + ".library.locked"));
        return InteractionResult.SUCCESS;
    }

    // ---- The activation key: copy <-> cut ----

    @Override
    public boolean canActivate(ItemStack stack)
    {
        return true;
    }

    @Override
    public void activate(ItemStack stack, ServerPlayer player)
    {
        IActivatable.toggle(stack, player, MESSAGE + "mode_cut", MESSAGE + "mode_copy");
    }

    // ---- Looks ----

    // Shimmers while it holds a copied drawer
    @Override
    public boolean isFoil(ItemStack stack)
    {
        return clipboard(stack) != null || super.isFoil(stack);
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, tooltip, flag);
        String key = "tooltip." + BibliomaniaReferences.MODID + ".copypasta.";
        tooltip.accept(Component.translatable(key + (cutting(stack) ? "mode_cut" : "mode_copy")).withStyle(ChatFormatting.GOLD));
        DrawerEntry held = clipboard(stack);
        if (held != null) tooltip.accept(Component.translatable(key + "holding", name(held)).withStyle(ChatFormatting.WHITE));
        tooltip.accept(Component.translatable(key + "use").withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable(key + "switch", Component.keybind(ActivatableBook.TOGGLE_KEY)).withStyle(ChatFormatting.GRAY));
        tooltip.accept(Component.translatable(key + "auto_fill").withStyle(ChatFormatting.GRAY));
    }
}
