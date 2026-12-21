package com.mowmaster.bibliomania.Items;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Library.LibraryLockable;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneControllable;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.function.Consumer;

// The Redstone Controller (a knife and a redstone torch): right-click one of Bibliomania's redstone blocks to switch
// how it uses redstone (RedstoneMode: default, toggled, pulsed; sneaking: the other way round), and hear and read what
// it does now. A Storage Detector's faces each have their own mode: the face clicked changes. Not while the block is
// sealed. Its use goes before the block's own right-click (LibraryToolEvents), so it doesn't set a pattern or a face.
public class RedstoneControllerItem extends Item
{
    public RedstoneControllerItem(Properties properties)
    {
        super(properties);
    }

    @Override
    public InteractionResult useOn(UseOnContext context)
    {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        if (!(level.getBlockEntity(pos) instanceof RedstoneControllable controllable)) return InteractionResult.PASS;
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        Player player = context.getPlayer();
        if (controllable instanceof LibraryLockable lockable && lockable.isLocked())
        {
            if (player != null) LibraryQuillItem.message(player, "locked");
            return InteractionResult.SUCCESS;
        }
        Direction face = context.getClickedFace();
        RedstoneMode mode = controllable.redstoneMode(face).next(player != null && player.isShiftKeyDown() ? -1 : 1);
        controllable.setRedstoneMode(face, mode);
        // A comparator's click, higher for each mode
        level.playSound(null, pos, SoundEvents.COMPARATOR_CLICK, SoundSource.BLOCKS, 0.6f, 0.5f + 0.15f * mode.ordinal());
        if (player != null) player.sendOverlayMessage(controllable.describeRedstone(face));
        return InteractionResult.SUCCESS;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, TooltipDisplay display,
                                Consumer<Component> tooltip, TooltipFlag flag)
    {
        super.appendHoverText(stack, context, display, tooltip, flag);
        tooltip.accept(Component.translatable("tooltip." + BibliomaniaReferences.MODID + ".redstone_controller").withStyle(ChatFormatting.GRAY));
    }
}
