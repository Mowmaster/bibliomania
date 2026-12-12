package com.mowmaster.bibliomania.ClientSide;

import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.BreakfastBook.BreakfastBookItem;
import com.mowmaster.mowlib.client.ClientActivations;
import com.mowmaster.mowlib.client.MowLibKeyMappings;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

// Eating from a held Breakfast Club with MowLib's activation key (default V) instead of right-click: hold it to eat the
// selected food, as right-click would, but never touching the block you look at (handy at a crafting table or chest).
// Keep holding to eat again, as with right-click.
// How: pressing the key uses the book as an item (gameMode.useItem: the same as right-clicking at nothing, sent to the
// server), which starts eating (BreakfastBookItem#use). Vanilla stops eating the moment the use key (right mouse) isn't
// down, so for the ticks the activation key is held while eating, the use key is reported as down to the game's key
// handling and put back as it was at the end of the tick. Only while the book is being eaten from: right-click never
// reaches a block this way.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID, value = Dist.CLIENT)
public final class BreakfastKeyEating
{
    private BreakfastKeyEating() {}

    // Ticks between one food and the next while the key stays held (right-click's own pace)
    private static final int REPEAT_DELAY = 4;

    // Eating was started by the key (and the key hasn't been let go since)
    private static boolean byKey;
    private static InteractionHand hand = InteractionHand.MAIN_HAND;
    private static int delay;
    // The use key's real state, while this tick reports it as down (null: not changed this tick)
    private static Boolean realUseDown;

    // Called from BibliomaniaClient: the activation key on a held Breakfast Club (MowLib checks the main hand first)
    public static void register()
    {
        ClientActivations.register(stack -> stack.getItem() instanceof BreakfastBookItem, (stack, held) -> start(held));
    }

    private static void start(InteractionHand held)
    {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (player == null || minecraft.gameMode == null || player.isUsingItem()) return;
        byKey = true;
        hand = held;
        delay = REPEAT_DELAY;
        // useItem: right-click with an item at nothing, on the client and (as a packet) the server
        minecraft.gameMode.useItem(player, held);
    }

    private static boolean eatingFromBook(LocalPlayer player)
    {
        return player.isUsingItem() && player.getUseItem().getItem() instanceof BreakfastBookItem;
    }

    // Before the game reads its keys this tick: keep eating while the key is held
    @SubscribeEvent
    public static void onTickPre(ClientTickEvent.Pre event)
    {
        Minecraft minecraft = Minecraft.getInstance();
        LocalPlayer player = minecraft.player;
        if (!byKey || player == null) return;
        // Stonecutter: 26.2 moved the open screen from Minecraft to Minecraft.gui
        //? if >=26.2 {
        boolean screenOpen = minecraft.gui.screen() != null;
        //?} else
        //boolean screenOpen = minecraft.screen != null;
        if (!MowLibKeyMappings.ACTIVATE.isDown() || screenOpen)
        {
            // Let go (or a screen opened): vanilla stops eating as usual, since the use key isn't down
            byKey = false;
            return;
        }
        if (eatingFromBook(player))
        {
            KeyMapping use = minecraft.options.keyUse;
            realUseDown = use.isDown();
            use.setDown(true);
        }
    }

    // After it: put the use key back; once a food is eaten, start the next while the key is still held
    @SubscribeEvent
    public static void onTickPost(ClientTickEvent.Post event)
    {
        Minecraft minecraft = Minecraft.getInstance();
        if (realUseDown != null)
        {
            minecraft.options.keyUse.setDown(realUseDown);
            realUseDown = null;
        }
        LocalPlayer player = minecraft.player;
        if (!byKey || player == null || player.isUsingItem()) return;
        if (delay > 0)
        {
            delay--;
            return;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.getItem() instanceof BreakfastBookItem && MowLibKeyMappings.ACTIVATE.isDown()) start(hand);
        else byKey = false;
    }
}
