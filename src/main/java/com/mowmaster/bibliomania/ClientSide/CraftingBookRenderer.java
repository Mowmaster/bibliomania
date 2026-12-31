package com.mowmaster.bibliomania.ClientSide;

import com.mowmaster.mowlib.registry.MowLibItems;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.resources.Identifier;
import com.mojang.math.Axis;
import com.mowmaster.bibliomania.Blocks.Book.BookBlock;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookBlock;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingBookBlockEntity;
import com.mowmaster.bibliomania.Blocks.CraftingBook.CraftingContents;
import com.mowmaster.mowlib.block.HorizontalFacing;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Draws a placed Crafting Book's grid: each slot's item lying flat in its cell on the left page (with its count, the
// selected cell's item a little bigger; a tag cell: its tag's first item with a small Tag Getter in the corner), and
// what the grid makes on the right page. With more than one recipe to pick from, the result's slot is gold and the
// arrows to pick another lie under it. Places come from CraftingBookBlock
// (the same boxes its clicks use), in the north-facing model's pixels, turned the way the blockstate turns the model.
public class CraftingBookRenderer implements BlockEntityRenderer<CraftingBookBlockEntity, CraftingBookRenderer.State>
{
    private static final float PX = 1f / 16f;
    private static final float CELL_ITEM = 2.2f;
    private static final float SELECTED_ITEM = 2.6f;
    private static final float RESULT_ITEM = 5.5f;
    private static final float TEXT_HEIGHT = 1.2f;
    // The slot frames under the items: an inventory slot's look, the grid's cells square, the result's slot bigger
    // Drawn whole by this renderer, so they live outside textures/block/: everything there is stitched into the block
    // atlas, and these sizes (18 and 26, not multiples of 16) would turn mipmapping down for every block in the game
    private static final Identifier SLOT = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "textures/entity/crafting_book/crafting_slot.png");
    private static final Identifier OUTPUT_SLOT = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "textures/entity/crafting_book/crafting_output_slot.png");
    private static final Identifier OUTPUT_SLOT_GOLD = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "textures/entity/crafting_book/crafting_output_slot_gold.png");
    // The books' arrows (16x16: blue back / forward on the top row, as the models' page arrows use the grey bottom row)
    private static final Identifier ARROWS = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "textures/block/book/arrows.png");
    private static final float ARROW_SIZE = 2.5f;
    private static final float TAG_ICON = 1.4f;
    private static final float CELL_SLOT = 2.5f;
    private static final float OUTPUT_SLOT_SIZE = 6.5f;

    private final ItemModelResolver itemModelResolver;

    public CraftingBookRenderer(BlockEntityRendererProvider.Context context)
    {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public State createRenderState()
    {
        return new State();
    }

    @Override
    public void extractRenderState(CraftingBookBlockEntity book, State state, float partialTick, Vec3 cameraPos,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay)
    {
        BlockEntityRenderer.super.extractRenderState(book, state, partialTick, cameraPos, crumblingOverlay);
        state.turns = HorizontalFacing.quarterTurns(book.getBlockState().getValue(BookBlock.FACING));
        state.top = CraftingBookBlock.PAGE_TOP[book.getBlockState().getValue(BookBlock.THICKNESS)];
        CraftingContents contents = book.contents();
        state.selected = contents.selected();
        state.recipeChoice = contents.hasRecipeChoice();
        // The Tag Getter drawn in tag cells' corners (only looked up when there are any)
        if (!contents.tags().isEmpty())
        {
            itemModelResolver.updateForTopItem(state.tagIcon, new ItemStack(MowLibItems.TAG_GETTER.get()), ItemDisplayContext.FIXED, book.getLevel(), null, 30);
        }
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            state.counts[slot] = contents.amount(slot);
            state.tags[slot] = contents.isTag(slot);
            // FIXED: an item frame's flat look
            itemModelResolver.updateForTopItem(state.items[slot], contents.one(slot), ItemDisplayContext.FIXED, book.getLevel(), null, slot);
        }
        ItemStack result = contents.resultStack();
        state.resultCount = result.getCount();
        state.craftable = contents.craftableItems();
        itemModelResolver.updateForTopItem(state.result, result, ItemDisplayContext.FIXED, book.getLevel(), null, 20);
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera)
    {
        poseStack.pushPose();
        // Into the north-facing model's frame: the blockstate's y rotation is clockwise seen from above (negative here)
        poseStack.translate(0.5, 0, 0.5);
        poseStack.rotate(Axis.YP.rotationDegrees(-90f * state.turns));
        poseStack.translate(-0.5, 0, -0.5);
        Font font = Minecraft.getInstance().font;
        // The slots first, just above the page; the result's slot always (the 10th "slot")
        float resultX = (float) (CraftingBookBlock.OUTPUT_BOX.minX() + CraftingBookBlock.OUTPUT_BOX.maxX()) / 2;
        float resultZ = (float) (CraftingBookBlock.OUTPUT_BOX.minZ() + CraftingBookBlock.OUTPUT_BOX.maxZ()) / 2;
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            float x = (CraftingBookBlock.CELL_X[slot % 3] + CraftingBookBlock.CELL_X[slot % 3 + 1]) / 2;
            float z = (CraftingBookBlock.CELL_Z[slot / 3] + CraftingBookBlock.CELL_Z[slot / 3 + 1]) / 2;
            square(poseStack, collector, SLOT, x, z, CELL_SLOT, state.top + 0.05f, state.lightCoords);
        }
        square(poseStack, collector, state.recipeChoice ? OUTPUT_SLOT_GOLD : OUTPUT_SLOT, resultX, resultZ, OUTPUT_SLOT_SIZE, state.top + 0.05f, state.lightCoords);
        if (state.recipeChoice)
        {
            // The arrows in the middle of their click boxes (CraftingBookBlock.RECIPE_BACK / RECIPE_FORWARD)
            float arrowZ = (float) (CraftingBookBlock.RECIPE_BACK.minZ() + CraftingBookBlock.RECIPE_BACK.maxZ()) / 2;
            float backX = (float) (CraftingBookBlock.RECIPE_BACK.minX() + CraftingBookBlock.RECIPE_BACK.maxX()) / 2;
            float forwardX = (float) (CraftingBookBlock.RECIPE_FORWARD.minX() + CraftingBookBlock.RECIPE_FORWARD.maxX()) / 2;
            square(poseStack, collector, ARROWS, backX, arrowZ, ARROW_SIZE, state.top + 0.05f, state.lightCoords, 0f, 0f, 0.5f, 0.5f);
            square(poseStack, collector, ARROWS, forwardX, arrowZ, ARROW_SIZE, state.top + 0.05f, state.lightCoords, 0.5f, 0f, 1f, 0.5f);
        }
        for (int slot = 0; slot < CraftingContents.SIZE; slot++)
        {
            if (state.items[slot].isEmpty()) continue;
            float x = (CraftingBookBlock.CELL_X[slot % 3] + CraftingBookBlock.CELL_X[slot % 3 + 1]) / 2;
            float z = (CraftingBookBlock.CELL_Z[slot / 3] + CraftingBookBlock.CELL_Z[slot / 3 + 1]) / 2;
            float size = slot == state.selected ? SELECTED_ITEM : CELL_ITEM;
            item(poseStack, collector, state.items[slot], x, z, size, state.top + 0.2f, state.lightCoords);
            // A tag cell: a small Tag Getter in its bottom right corner, over the item
            if (state.tags[slot]) item(poseStack, collector, state.tagIcon, x + 0.7f, z + 0.7f, TAG_ICON, state.top + 0.35f, state.lightCoords);
            if (state.counts[slot] > 1) text(poseStack, collector, font, Integer.toString(state.counts[slot]), x + 1.2f, z + 1.2f, state.top + 0.4f, WHITE, state.lightCoords);
        }
        if (!state.result.isEmpty())
        {
            float x = resultX, z = resultZ;
            item(poseStack, collector, state.result, x, z, RESULT_ITEM, state.top + 0.2f, state.lightCoords);
            if (state.resultCount > 1) text(poseStack, collector, font, Integer.toString(state.resultCount), x + 3f, z + 3f, state.top + 0.4f, WHITE, state.lightCoords);
            // How many times it can be made, under the result's slot
            text(poseStack, collector, font, "x" + state.craftable, x + 3.25f, z + 5.0f, state.top + 0.4f, BLACK, state.lightCoords);
        }
        poseStack.popPose();
    }

    // One item lying on the page, centred at (x, z) in pixels, its top away from the reader (as RequestorRenderer).
    // y: height in pixels
    private static void item(PoseStack poseStack, SubmitNodeCollector collector, ItemStackRenderState item, float x, float z, float size, float y, int light)
    {
        poseStack.pushPose();
        poseStack.translate(x * PX, y * PX, z * PX);
        poseStack.rotate(Axis.XP.rotationDegrees(90));
        poseStack.rotate(Axis.ZP.rotationDegrees(180));
        poseStack.scale(size * PX, size * PX, 0.05f * PX * 16);
        item.submit(poseStack, collector, light, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    // Text lying face up on the page, its bottom right corner at (x, z) in pixels
    private static void text(PoseStack poseStack, SubmitNodeCollector collector, Font font, String string, float x, float z, float y, int color, int light)
    {
        FormattedCharSequence text = Component.literal(string).getVisualOrderText();
        float scale = TEXT_HEIGHT * PX / font.lineHeight;
        poseStack.pushPose();
        poseStack.translate(x * PX, y * PX, z * PX);
        poseStack.rotate(Axis.XP.rotationDegrees(-90));
        poseStack.scale(scale, -scale, scale);
        collector.submitText(poseStack, -font.width(text), -font.lineHeight, text, false, Font.DisplayMode.POLYGON_OFFSET,
                light, color, 0, 0);
        poseStack.popPose();
    }

    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    // A square of `texture` lying face up on the page, centred at (x, z), `size` pixels across, at height y (pixels).
    // Its top (v 0) is away from the reader. Corners go round as vanilla's up faces do (counter-clockwise from above).
    private static void square(PoseStack poseStack, SubmitNodeCollector collector, Identifier texture, float x, float z, float size, float y, int light)
    {
        square(poseStack, collector, texture, x, z, size, y, light, 0f, 0f, 1f, 1f);
    }

    // The same with part of the texture: u0..u1 across, v0..v1 down (0-1)
    private static void square(PoseStack poseStack, SubmitNodeCollector collector, Identifier texture, float x, float z, float size, float y, int light,
                               float u0, float v0, float u1, float v1)
    {
        float x0 = (x - size / 2) * PX, x1 = (x + size / 2) * PX, z0 = (z - size / 2) * PX, z1 = (z + size / 2) * PX, yy = y * PX;
        collector.submitCustomGeometry(poseStack, RenderTypes.entityTranslucent(texture), (pose, buffer) -> {
            vertex(buffer, pose, x0, yy, z0, u0, v0, light);
            vertex(buffer, pose, x0, yy, z1, u0, v1, light);
            vertex(buffer, pose, x1, yy, z1, u1, v1, light);
            vertex(buffer, pose, x1, yy, z0, u1, v0, light);
        });
    }

    private static void vertex(VertexConsumer buffer, PoseStack.Pose pose, float x, float y, float z, float u, float v, int light)
    {
        buffer.addVertex(pose, x, y, z).setColor(WHITE).setUv(u, v).setOverlay(OverlayTexture.NO_OVERLAY).setLight(light)
                .setNormal(pose, 0, 1, 0);
    }

    public static class State extends BlockEntityRenderState
    {
        int turns;
        float top;
        int selected;
        int resultCount;
        long craftable;
        boolean recipeChoice;
        final int[] counts = new int[CraftingContents.SIZE];
        final boolean[] tags = new boolean[CraftingContents.SIZE];
        final ItemStackRenderState[] items = new ItemStackRenderState[CraftingContents.SIZE];
        final ItemStackRenderState result = new ItemStackRenderState();
        final ItemStackRenderState tagIcon = new ItemStackRenderState();

        {
            for (int slot = 0; slot < CraftingContents.SIZE; slot++) items[slot] = new ItemStackRenderState();
        }
    }
}
