package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.mowmaster.bibliomania.Blocks.Lectern.ReadingLecternBlock;
import com.mowmaster.bibliomania.Blocks.Lectern.ReadingLecternBlockEntity;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.BlockModelRenderState;
import net.minecraft.client.renderer.block.model.BlockDisplayContext;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.client.renderer.item.ItemModelResolver;
import net.minecraft.client.renderer.item.ItemStackRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

// Draws a Reading Lectern's open page just above its top:
// - a page of items: the item, spinning slowly (on a Half Reading Lectern, a screen: flat on its board, facing out)
// - a whole book: that book as it looks placed, smaller: its block model (open pages, thickness) and whatever its own
//   renderer draws on it (the Almanac's crop, the Ledger's villager, a storage book's sphere...). The book's
//   block entity is a client-only copy made from the book item (ReadingLecternBlockEntity#getDisplayBook); its
//   renderer is found the normal way (the dispatcher) and run here, inside this lectern's pose.
public class ReadingLecternRenderer implements BlockEntityRenderer<ReadingLecternBlockEntity, ReadingLecternRenderer.State>
{
    private static final BlockDisplayContext DISPLAY = BlockDisplayContext.create();
    private static final float ITEM_SCALE = 0.75f;
    // The model's top is tipped 22.5 degrees; a screen's book stands upright
    private static final float TILT = 22.5f;
    private static final float SCREEN_TILT = 90f;
    // A screen's item: pixels across, flat on the board
    private static final float SCREEN_ITEM = 10f;
    private static final float PX = 1f / 16f;
    // Degrees a tick
    private static final float SPIN_SPEED = 2f;

    private final ItemModelResolver itemModelResolver;

    public ReadingLecternRenderer(BlockEntityRendererProvider.Context context)
    {
        this.itemModelResolver = context.itemModelResolver();
    }

    @Override
    public State createRenderState()
    {
        return new State();
    }

    @Override
    public void extractRenderState(ReadingLecternBlockEntity lectern, State state, float partialTick, Vec3 cameraPos,
                                   ModelFeatureRenderer.@Nullable CrumblingOverlay crumblingOverlay)
    {
        BlockEntityRenderer.super.extractRenderState(lectern, state, partialTick, cameraPos, crumblingOverlay);
        Level level = lectern.getLevel();
        state.facing = lectern.getBlockState().getValue(ReadingLecternBlock.FACING);
        // Where the book or item goes: the block's desk (the Half Reading Lectern's is smaller, in half the block)
        state.desk = lectern.getBlockState().getBlock() instanceof ReadingLecternBlock block ? block.desk(lectern.getBlockState()) : ReadingLecternBlock.FULL_DESK;
        state.spin = level == null ? 0f : ((level.getGameTime() % 360) + partialTick) * SPIN_SPEED;
        state.book = null;
        state.hasBookModel = false;
        BlockEntity book = lectern.getDisplayBook();
        if (book != null)
        {
            Minecraft.getInstance().getBlockModelResolver().update(state.bookModel, book.getBlockState(), DISPLAY);
            state.hasBookModel = true;
            state.book = BookRender.extract(book, partialTick, cameraPos);
            itemModelResolver.updateForTopItem(state.item, ItemStack.EMPTY, ItemDisplayContext.GROUND, level, null, 0);
        }
        else
        {
            // FIXED (as in an item frame) lies flat on a screen's board; GROUND spins over a lectern's top
            itemModelResolver.updateForTopItem(state.item, lectern.getShown(), state.desk.screen() ? ItemDisplayContext.FIXED : ItemDisplayContext.GROUND,
                    level, null, 0);
        }
    }

    @Override
    public void submit(State state, PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera)
    {
        ReadingLecternBlock.Desk desk = state.desk;
        // The desk's "towards the back" (+z as modelled facing north) is the way the lectern doesn't face
        float backX = -state.facing.getStepX(), backZ = -state.facing.getStepZ();
        if (state.hasBookModel)
        {
            poseStack.pushPose();
            // On the top (the desk's book spot), turned like the lectern (the book's own model and renderer already
            // face its FACING, which is the lectern's), shrunk round the middle of its block space
            poseStack.translate(0.5 + backX * desk.bookZ() * PX, desk.bookY() * PX, 0.5 + backZ * desk.bookZ() * PX);
            // Tilted to lie on the slanted top, like a vanilla lectern's book: turned into the lectern's own frame
            // (facing north: the reader at the north, the top rising to the south), tipped so the far side rises,
            // then turned back (the book's model and renderer turn themselves by their FACING, the lectern's)
            float facingTurn = modelRotation(state.facing);
            poseStack.rotate(Axis.YP.rotationDegrees(-facingTurn));
            // (a screen's book stood up facing the reader: its pages face out, the far side at the top)
            poseStack.rotate(Axis.XP.rotationDegrees(-(desk.screen() ? SCREEN_TILT : TILT)));
            poseStack.rotate(Axis.YP.rotationDegrees(facingTurn));
            // Half a turn: a placed book faces the way its placer looked, so as is it would face away from the reader
            poseStack.rotate(Axis.YP.rotationDegrees(180));
            poseStack.scale(desk.bookScale(), desk.bookScale(), desk.bookScale());
            poseStack.translate(-0.5, 0, -0.5);
            state.bookModel.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            if (state.book != null) state.book.submit(poseStack, collector, camera);
            poseStack.popPose();
            return;
        }
        if (state.item.isEmpty()) return;
        poseStack.pushPose();
        if (desk.screen())
        {
            // Into the model's frame (facing north), as the Card Catalog draws its drawers' icons, then flat on the
            // board facing out (a FIXED item already faces north here), squashed thin
            poseStack.translate(0.5, 0, 0.5);
            poseStack.rotate(Axis.YP.rotationDegrees(-modelRotation(state.facing)));
            poseStack.translate(-0.5, 0, -0.5);
            poseStack.translate(8 * PX, desk.itemY() * PX, (8 + desk.itemZ()) * PX);
            poseStack.scale(SCREEN_ITEM * PX, SCREEN_ITEM * PX, 0.05f);
            state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
            poseStack.popPose();
            return;
        }
        // Over the desk's item spot (a ground item's model already sits up off its origin): on a full lectern a little
        // towards the reader from the middle, along the way it faces
        poseStack.translate(0.5 + backX * desk.itemZ() * PX, desk.itemY() * PX, 0.5 + backZ * desk.itemZ() * PX);
        poseStack.rotate(Axis.YP.rotationDegrees(state.spin));
        poseStack.scale(ITEM_SCALE, ITEM_SCALE, ITEM_SCALE);
        state.item.submit(poseStack, collector, state.lightCoords, OverlayTexture.NO_OVERLAY, 0);
        poseStack.popPose();
    }

    // Blockstate y rotation for a facing (north as modelled, then clockwise)
    private static float modelRotation(Direction facing)
    {
        return switch (facing)
        {
            case EAST -> 90f;
            case SOUTH -> 180f;
            case WEST -> 270f;
            default -> 0f;
        };
    }

    // Another renderer and its render state, kept together. The type parameter S ties them: the state is the one
    // that renderer made, so it can be handed back to it (the dispatcher works the same way).
    record BookRender<S extends BlockEntityRenderState>(BlockEntityRenderer<?, S> renderer, S renderState)
    {
        // The book's renderer, asked for its render state; null if the book has no renderer
        static <E extends BlockEntity, S extends BlockEntityRenderState> @Nullable BookRender<S> extract(E book, float partialTick, Vec3 cameraPos)
        {
            BlockEntityRenderer<E, S> renderer = Minecraft.getInstance().getBlockEntityRenderDispatcher().getRenderer(book);
            if (renderer == null) return null;
            S renderState = renderer.createRenderState();
            renderer.extractRenderState(book, renderState, partialTick, cameraPos, null);
            return new BookRender<>(renderer, renderState);
        }

        void submit(PoseStack poseStack, SubmitNodeCollector collector, CameraRenderState camera)
        {
            renderer.submit(renderState, poseStack, collector, camera);
        }
    }

    public static class State extends BlockEntityRenderState
    {
        final ItemStackRenderState item = new ItemStackRenderState();
        final BlockModelRenderState bookModel = new BlockModelRenderState();
        boolean hasBookModel;
        @Nullable BookRender<?> book;
        Direction facing = Direction.NORTH;
        ReadingLecternBlock.Desk desk = ReadingLecternBlock.FULL_DESK;
        float spin;
    }
}
