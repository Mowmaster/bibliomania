package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.platform.NativeImage;
import com.mowmaster.bibliomania.Atlas.AtlasClientCache;
import com.mowmaster.bibliomania.Atlas.AtlasData;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import org.jetbrains.annotations.Nullable;

import java.util.List;

// The Atlas HUD's map (AtlasHud) as one texture, so the GUI gets one picture a frame instead of one rectangle per map
// pixel (thousands of them, each checked against all the others by the game's GUI renderer).
// - The picture: the frame, the paper, the ground (one texel per map pixel, in vanilla map colours) and the banner
//   flags and lodestone Xs, painted on the CPU into a NativeImage (a block of pixels in native memory) that belongs to
//   a DynamicTexture (a GPU texture made from that image), registered with the TextureManager under ID.
// - It's only painted again (and sent to the GPU with upload()) when something it shows changes: the block the player
//   stands on, the zoom, whether the map is unlocked, the tiles (AtlasClientCache.version), the markers or the
//   dimension. Standing still, nothing is redone.
// - The rest of the HUD (point-of-interest items, banner names, the player's dot, the corner heights, the tracker) is
//   drawn on top as before: a handful of calls.
// - The texture is let go (closed, freeing the GPU memory) when the map isn't shown, when leaving a world, and when
//   resources reload; it's made again the next time the map is drawn.
// The picture's pixels are the same rectangles the HUD used to fill, so it looks the same: the GUI's pose scales it
// like it scaled them, and a DynamicTexture samples NEAREST (no blurring between texels).
@EventBusSubscriber(modid = BibliomaniaReferences.MODID, value = Dist.CLIENT)
public final class AtlasMapTexture
{
    private AtlasMapTexture() {}

    // Room round the 64 x 64 map: the 2-pixel frame, and markers on the map's edge reaching past it (a banner's flag
    // reaches 3 pixels up from its spot)
    static final int MARGIN = 3;
    static final int SIZE = AtlasHud.MAP + 2 * MARGIN;

    private static final Identifier ID = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "atlas_hud_map");

    private static @Nullable DynamicTexture texture;

    // What the texture shows now
    private static int drawnX, drawnZ, drawnScale, drawnVersion;
    private static boolean drawnUnlocked;
    private static @Nullable List<AtlasData.Marker> drawnMarkers;
    private static @Nullable ResourceKey<Level> drawnDimension;

    // Draws the map in the current pose with its top-left map pixel at (left, top): one blit of the whole picture
    // (frame included, so it starts MARGIN pixels up and left of the map). Paints and uploads it first if needed.
    static void draw(GuiGraphicsExtractor graphics, int left, int top, int centerX, int centerZ, int scale, boolean unlocked,
                     List<AtlasData.Marker> markers, ResourceKey<Level> dimension)
    {
        boolean fresh = false;
        if (texture == null)
        {
            // A 70 x 70 texture; true: the image's memory starts cleared (calloc)
            texture = new DynamicTexture(() -> "Bibliomania Atlas map", SIZE, SIZE, true);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
            fresh = true;
        }
        if (fresh || centerX != drawnX || centerZ != drawnZ || scale != drawnScale || unlocked != drawnUnlocked
                || AtlasClientCache.version != drawnVersion || !dimension.equals(drawnDimension) || !markers.equals(drawnMarkers))
        {
            NativeImage image = texture.getPixels();
            if (image == null) return;
            paint(image, centerX, centerZ, scale, unlocked, markers, dimension);
            // The image to the GPU (the whole of it: 70 x 70 x 4 bytes)
            texture.upload();
            drawnX = centerX;
            drawnZ = centerZ;
            drawnScale = scale;
            drawnUnlocked = unlocked;
            drawnVersion = AtlasClientCache.version;
            drawnMarkers = markers;
            drawnDimension = dimension;
        }
        // GUI_TEXTURED: the GUI's textured, see-through pipeline. Arguments: where (x, y), the texture's corner to start
        // from (u, v), how much of it (width, height) and its full size: the whole texture, 1 GUI pixel per texel
        graphics.blit(RenderPipelines.GUI_TEXTURED, ID, left - MARGIN, top - MARGIN, 0f, 0f, SIZE, SIZE, SIZE, SIZE);
    }

    // Lets the texture go (closed by the TextureManager: its GPU memory is freed). Safe to call any time.
    public static void release()
    {
        if (texture == null) return;
        Minecraft.getInstance().getTextureManager().release(ID);
        texture = null;
        drawnMarkers = null;
        drawnDimension = null;
    }

    // ---- Painting (map pixel (x, z) is image pixel (x + MARGIN, z + MARGIN)) ----

    private static void paint(NativeImage image, int centerX, int centerZ, int scale, boolean unlocked,
                              List<AtlasData.Marker> markers, ResourceKey<Level> dimension)
    {
        int map = AtlasHud.MAP;
        // See-through outside the frame, then the frame and the paper (colours are ARGB: setPixel / fillRect take ARGB)
        image.fillRect(0, 0, SIZE, SIZE, 0);
        rect(image, -2, -2, map + 2, map + 2, AtlasHud.BORDER);
        rect(image, 0, 0, map, map, AtlasHud.PAPER);
        // The ground: one pixel per `scale` blocks, read at the pixel's top-left block. A map the Atlas hasn't unlocked
        // stays blank paper.
        for (int px = 0; unlocked && px < map; px++)
        {
            for (int pz = 0; pz < map; pz++)
            {
                int packed = AtlasClientCache.color(centerX + (px - map / 2) * scale, centerZ + (pz - map / 2) * scale);
                // 0-3: not explored (the "none" colour): the paper shows
                if (packed <= 3) continue;
                // getColorFromPackedId: vanilla's (opaque) ARGB colour for a packed map colour
                image.setPixel(px + MARGIN, pz + MARGIN, MapColor.getColorFromPackedId(packed));
            }
        }
        // Banner flags and lodestone Xs, in the markers' order (as AtlasHud#drawMarker draws them)
        for (AtlasData.Marker marker : markers)
        {
            if (!marker.dimension().equals(dimension)) continue;
            int mx = map / 2 + Math.floorDiv(marker.pos().getX() - centerX, scale);
            int mz = map / 2 + Math.floorDiv(marker.pos().getZ() - centerZ, scale);
            if (mx < 0 || mx >= map || mz < 0 || mz >= map) continue;
            switch (marker.kind())
            {
                case BANNER ->
                {
                    // A dark pole and the banner's colour
                    rect(image, mx - 1, mz - 3, mx, mz + 3, 0xFF3A2A1A);
                    rect(image, mx, mz - 3, mx + 3, mz + 1, 0xFF000000 | marker.color());
                }
                case LODESTONE ->
                {
                    // A red X
                    for (int step = -2; step <= 2; step++)
                    {
                        rect(image, mx + step, mz + step, mx + step + 1, mz + step + 1, 0xFFD02020);
                        rect(image, mx + step, mz - step, mx + step + 1, mz - step + 1, 0xFFD02020);
                    }
                }
                default -> {}
            }
        }
    }

    // Fills map pixels x0..x1-1, z0..z1-1 (like GuiGraphics#fill), cut to the image
    private static void rect(NativeImage image, int x0, int z0, int x1, int z1, int argb)
    {
        int left = Math.max(0, x0 + MARGIN), top = Math.max(0, z0 + MARGIN);
        int right = Math.min(SIZE, x1 + MARGIN), bottom = Math.min(SIZE, z1 + MARGIN);
        if (right <= left || bottom <= top) return;
        image.fillRect(left, top, right - left, bottom - top, argb);
    }

    // ---- Letting go ----

    // Leaving a world (or server)
    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event)
    {
        release();
    }

    // Resource reloads (F3+T, resource packs): a reload listener that lets it go; it's painted again afterwards.
    // ResourceManagerReloadListener has one method, so a lambda (manager -> ...) can be one.
    @SubscribeEvent
    public static void onAddReloadListeners(AddClientReloadListenersEvent event)
    {
        event.addListener(ID, (ResourceManagerReloadListener) manager -> release());
    }
}
