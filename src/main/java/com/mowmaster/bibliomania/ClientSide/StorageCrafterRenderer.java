package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mowmaster.bibliomania.Blocks.CardCatalog.DrawerEntry;
import com.mowmaster.bibliomania.Blocks.Crafter.StorageCrafterBlockEntity;
import com.mowmaster.mowlib.client.CBItemRenderer;
import com.mowmaster.mowlib.client.FaceItemRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
//? if >=26.2
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Draws each Storage Crafter face's book as a Card Catalog drawer shows it: what it makes, flat in the window in the
// middle of the face, with a small crafting table in the window's bottom left corner (MowLib's FaceItemRenderer, lit by
// the light in front of each face); and under the window how many times the library can supply it ("x12", grey at
// "x0"), or a red "?" while its book isn't in the library.
public class StorageCrafterRenderer extends CBItemRenderer<StorageCrafterBlockEntity, StorageCrafterRenderer.State>
{
    // The result's size in pixels (the window is 6 across), the badge's, and how far out from the face they sit (the
    // badge in front of the result)
    private static final float ITEM_SIZE = 5f;
    private static final float BADGE_SIZE = 2.4f;
    private static final float BADGE_OFFSET = -2.2f;
    private static final float LIFT = 0.15f;
    private static final float BADGE_LIFT = 0.3f;
    private static final float PX = 1f / 16f;
    // The count: this many pixels tall, its middle this far below the face's middle (under the window)
    private static final float TEXT_HEIGHT = 2f;
    private static final float TEXT_UP = -5f;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GREY = 0xFFA0A0A0;
    private static final int RED = 0xFFFF5555;

    public StorageCrafterRenderer(BlockEntityRendererProvider.Context context)
    {
        super(context);
    }

    @Override
    public State createRenderState()
    {
        return new State();
    }

    @Override
    public void extractRenderState(StorageCrafterBlockEntity crafter, State state, float partialTick, Vec3 cameraPos,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay)
    {
        super.extractRenderState(crafter, state, partialTick, cameraPos, crumblingOverlay);
        for (Direction face : Direction.values())
        {
            int index = face.get3DDataValue();
            DrawerEntry entry = crafter.face(face);
            // FIXED: an item frame's flat look; separate seeds so the two items of a face don't share one
            resolve(state.items[index], entry == null ? ItemStack.EMPTY : entry.icon(), ItemDisplayContext.FIXED, crafter.getLevel(), index);
            resolve(state.badges[index], entry == null ? ItemStack.EMPTY : entry.badge(), ItemDisplayContext.FIXED, crafter.getLevel(), 6 + index);
            int count = crafter.craftable(face);
            state.labels[index] = entry == null ? null : count < 0 ? "?" : "x" + count;
            state.colors[index] = count < 0 ? RED : count == 0 ? GREY : WHITE;
            // The light of the space in front of the face (inside the solid block it's dark)
            // Stonecutter: 26.2 moved getLightCoords from LevelRenderer to LightCoordsUtil (the line after "else" is 26.1's)
            //? if >=26.2 {
            if (crafter.getLevel() != null) state.light[index] = LightCoordsUtil.getLightCoords(crafter.getLevel(), crafter.getBlockPos().relative(face));
            //?} else
            //if (crafter.getLevel() != null) state.light[index] = net.minecraft.client.renderer.LevelRenderer.getLightCoords(crafter.getLevel(), crafter.getBlockPos().relative(face));
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera)
    {
        for (Direction face : Direction.values())
        {
            int index = face.get3DDataValue();
            // The result in the middle of the face (0 right, 0 up); the badge down and to the left, in front of it
            FaceItemRenderer.submit(poseStack, collector, state.items[index], face, 0, 0, ITEM_SIZE, LIFT, state.light[index]);
            FaceItemRenderer.submit(poseStack, collector, state.badges[index], face, BADGE_OFFSET, BADGE_OFFSET, BADGE_SIZE, BADGE_LIFT, state.light[index]);
            if (state.labels[index] != null) label(poseStack, collector, state.labels[index], face, state.colors[index], state.light[index]);
        }
    }

    // The count, centred under the window, turned onto the face as StorageDetectorRenderer turns its counts
    private static void label(PoseStack poseStack, SubmitNodeCollector collector, String label, Direction face, int color, int light)
    {
        Font font = Minecraft.getInstance().font;
        FormattedCharSequence text = Component.literal(label).getVisualOrderText();
        float scale = TEXT_HEIGHT * PX / font.lineHeight;
        poseStack.pushPose();
        poseStack.translate(0.5, 0.5, 0.5);
        switch (face)
        {
            case SOUTH -> poseStack.rotate(Axis.YP.rotationDegrees(180));
            case EAST -> poseStack.rotate(Axis.YP.rotationDegrees(-90));
            case WEST -> poseStack.rotate(Axis.YP.rotationDegrees(90));
            case UP ->
            {
                poseStack.rotate(Axis.XP.rotationDegrees(90));
                poseStack.rotate(Axis.ZP.rotationDegrees(180));
            }
            case DOWN -> poseStack.rotate(Axis.XP.rotationDegrees(-90));
            default -> {}
        }
        // On the north face, seen from the north: up is +y; the face is at z = -0.5
        poseStack.translate(0, TEXT_UP * PX, -0.5 - LIFT * PX);
        poseStack.scale(-scale, -scale, -scale);
        // POLYGON_OFFSET: drawn a touch in front of what's under it (like sign text), so it never flickers
        collector.submitText(poseStack, -font.width(text) / 2f, -font.lineHeight / 2f, text, false, Font.DisplayMode.POLYGON_OFFSET,
                light, color, 0, 0);
        poseStack.popPose();
    }

    public static class State extends BlockEntityRenderState
    {
        final ItemStackRenderState[] items = newStates(6);
        final ItemStackRenderState[] badges = newStates(6);
        final int[] light = new int[6];
        // Each face's count ("x12", "?"), null with no book, and its colour
        final String[] labels = new String[6];
        final int[] colors = new int[6];
    }
}
