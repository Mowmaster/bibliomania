package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Blocks.Book.BookBlockEntity;
import com.mowmaster.bibliomania.Blocks.Book.Grave;
import com.mowmaster.mowlib.blockentity.ClientLoadedBlockEntities;
import com.mowmaster.mowlib.client.BeamRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ExtractLevelRenderStateEvent;
import net.neoforged.neoforge.client.event.SubmitCustomGeometryEvent;

import java.util.ArrayList;
import java.util.List;

// A beacon-style beam over each of the player's own free graves (Books of Death placed when they died, see
// EventHandlers/DeathBookHandler), from the book up to the top of the world. Only the owner sees it: every client
// draws only the graves whose owner is its own player. The graves come from MowLib's ClientLoadedBlockEntities (books
// add themselves when loaded on the client), so a beam shows as far as the client has the book's chunk loaded.
// Drawn like MowLib's link beams (client/LinkBeams): ExtractLevelRenderStateEvent copies the beams into the frame,
// SubmitCustomGeometryEvent draws them with MowLib's BeamRenderer and the beacon's own render type.
@EventBusSubscriber(modid = BibliomaniaReferences.MODID, value = Dist.CLIENT)
public final class GraveBeams
{
    private GraveBeams() {}

    private static final Identifier TEXTURE = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "textures/misc/grave_beam.png");
    private static final ContextKey<Frame> BEAMS = new ContextKey<>(Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "grave_beams"));
    private static final float HALF_WIDTH = 0.2f;
    private static final float REPEATS_PER_BLOCK = 0.25f;
    // Texture lengths per tick (slides upwards)
    private static final float SPEED = 0.02f;
    // A pale soul-fire blue, a little see-through
    private static final int COLOR = 0xC09FE8FF;

    private record Beam(Vec3 from, Vec3 to) {}

    private record Frame(List<Beam> beams, float time) {}

    @SubscribeEvent
    public static void extract(ExtractLevelRenderStateEvent event)
    {
        LocalPlayer player = Minecraft.getInstance().player;
        ClientLevel level = event.getLevel();
        if (player == null) return;
        List<Beam> beams = new ArrayList<>();
        for (BookBlockEntity book : ClientLoadedBlockEntities.all(BookBlockEntity.class, level))
        {
            Grave grave = book.getGrave();
            if (grave == null || !grave.owner().equals(player.getUUID())) continue;
            // Only while the level still has this very book there: a removed grave's client copy isn't always told it
            // was removed (so it would stay in the list and keep its beam), but the level no longer holds it
            if (level.getBlockEntity(book.getBlockPos()) != book) continue;
            Vec3 bottom = Vec3.atBottomCenterOf(book.getBlockPos()).add(0, 0.1, 0);
            beams.add(new Beam(bottom, new Vec3(bottom.x, level.getMaxY() + 1, bottom.z)));
        }
        if (beams.isEmpty()) return;
        float partialTick = event.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        event.getRenderState().setRenderData(BEAMS, new Frame(beams, level.getGameTime() + partialTick));
    }

    @SubscribeEvent
    public static void submit(SubmitCustomGeometryEvent event)
    {
        Frame frame = event.getLevelRenderState().getRenderData(BEAMS);
        if (frame == null) return;
        Vec3 camera = event.getLevelRenderState().cameraRenderState.pos;
        PoseStack poseStack = event.getPoseStack();
        event.getSubmitNodeCollector().submitCustomGeometry(poseStack, RenderTypes.beaconBeam(TEXTURE, true), (pose, buffer) -> {
            for (Beam beam : frame.beams())
            {
                BeamRenderer.strip(pose, buffer, beam.from().subtract(camera), beam.to().subtract(camera), HALF_WIDTH, COLOR, REPEATS_PER_BLOCK, frame.time() * SPEED);
            }
        });
    }
}
