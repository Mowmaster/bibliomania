package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mowmaster.bibliomania.Blocks.Redstone.RedstoneMode;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import com.mowmaster.bibliomania.Blocks.Detector.StorageDetectorBlockEntity;
import com.mowmaster.mowlib.client.CBItemRenderer;
import com.mowmaster.mowlib.client.FaceItemRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
//? if >=26.2
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Draws each Storage Detector face's item flat in the window in the middle of that face (the texture's centre square),
// with MowLib's FaceItemRenderer (lit by the light in front of each face), and its count under it: "<5" (a signal while
// fewer than 5 are stored), ">5" (while more than 5), in gold for a face that pulses (RedstoneMode).
public class StorageDetectorRenderer extends CBItemRenderer<StorageDetectorBlockEntity, StorageDetectorRenderer.State>
{
    // The item's size in pixels (the window is 6 across), and how far out from the face it sits
    private static final float ITEM_SIZE = 5f;
    private static final float LIFT = 0.15f;
    private static final float PX = 1f / 16f;
    // The count: this many pixels tall, its middle this far below the face's middle (under the window)
    private static final float TEXT_HEIGHT = 2f;
    private static final float TEXT_UP = -5f;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GOLD = 0xFFFFAA00;

    public StorageDetectorRenderer(BlockEntityRendererProvider.Context context)
    {
        super(context);
    }

    @Override
    public State createRenderState()
    {
        return new State();
    }

    @Override
    public void extractRenderState(StorageDetectorBlockEntity detector, State state, float partialTick, Vec3 cameraPos,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay)
    {
        super.extractRenderState(detector, state, partialTick, cameraPos, crumblingOverlay);
        for (Direction face : Direction.values())
        {
            int index = face.get3DDataValue();
            // FIXED: an item frame's flat look
            resolve(state.items[index], detector.item(face), ItemDisplayContext.FIXED, detector.getLevel(), index);
            RedstoneMode mode = detector.redstoneMode(face);
            state.labels[index] = detector.item(face).isEmpty() ? null : (mode == RedstoneMode.TOGGLED ? ">" : "<") + detector.count(face);
            state.colors[index] = mode == RedstoneMode.PULSED ? GOLD : WHITE;
            // The light of the space in front of the face (inside the solid block it's dark)
            // Stonecutter: 26.2 moved getLightCoords from LevelRenderer to LightCoordsUtil (the line after "else" is 26.1's)
            //? if >=26.2 {
            if (detector.getLevel() != null) state.light[index] = LightCoordsUtil.getLightCoords(detector.getLevel(), detector.getBlockPos().relative(face));
            //?} else
            //if (detector.getLevel() != null) state.light[index] = net.minecraft.client.renderer.LevelRenderer.getLightCoords(detector.getLevel(), detector.getBlockPos().relative(face));
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera)
    {
        for (Direction face : Direction.values())
        {
            int index = face.get3DDataValue();
            // In the middle of the face (0 right, 0 up)
            FaceItemRenderer.submit(poseStack, collector, state.items[index], face, 0, 0, ITEM_SIZE, LIFT, state.light[index]);
            if (state.labels[index] != null) count(poseStack, collector, state.labels[index], face, state.colors[index], state.light[index]);
        }
    }

    // The count, centred under the window. Turned onto the face the same way FaceItemRenderer turns an item onto it,
    // then scaled by -1 on every axis: that turns the text (laid out across x and down y) the same way round as the
    // proven top-face counts (RequestorRenderer: a quarter turn back round x, y flipped), so it reads upright from in
    // front of each face.
    private static void count(PoseStack poseStack, SubmitNodeCollector collector, String label, Direction face, int color, int light)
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
        final int[] light = new int[6];
        // Each face's count ("<5"), null with no item, and its colour
        final String[] labels = new String[6];
        final int[] colors = new int[6];
    }
}
