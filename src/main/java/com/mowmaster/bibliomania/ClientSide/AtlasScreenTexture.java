package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.platform.NativeImage;
import com.mowmaster.bibliomania.Atlas.AtlasClientCache;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.MapColor;
import org.jetbrains.annotations.Nullable;

// The full Atlas map's ground (AtlasScreen) as one texture, like the HUD map's (AtlasMapTexture): one texel per map
// cell in view, so a frame is one picture instead of a rectangle per run of cells (tens of thousands on a big,
// explored map, each checked against the others by the GUI renderer).
// - Its size is the cells that fit across and down the map, plus one each way for the part-cells at the edges; it's
//   only made again when that changes (zoom level, window size).
// - It's painted again (and uploaded) when the view's first cell or the zoom change (dragging repaints once per cell
//   moved, not per frame), and when tiles arrive (AtlasClientCache.version), at most five times a second. Each texel is its cell's top-left block's colour,
//   see-through where nothing is explored (the screen's paper shows through).
// - Drawn with one blit: moved by the part of a cell the view is off by, scaled up to the cell size (a DynamicTexture
//   samples NEAREST: crisp cells) and cut to the map's area with a scissor.
// AtlasScreen lets it go when it closes.
final class AtlasScreenTexture
{
    private AtlasScreenTexture() {}

    private static final Identifier ID = Identifier.fromNamespaceAndPath(BibliomaniaReferences.MODID, "atlas_screen_map");

    private static @Nullable DynamicTexture texture;
    private static int columns, rows;
    // What it shows now, and when it was painted (System.nanoTime)
    private static long drawnColumn, drawnRow;
    private static int drawnBlocks, drawnVersion;
    private static long paintedAt;
    // New tiles alone (the map filling in while it streams) repaint it at most this often; moving or zooming the view
    // repaints it straight away
    private static final long TILES_REPAINT_NANOS = 200_000_000L;

    // The map's area (left, top, right, bottom); where the first cell's top-left corner is (startX, startZ, at most a
    // cell up and left of the area); which cell that is (firstColumn, firstRow: block x / z divided by `blocks`); the
    // cell size in pixels and blocks per cell
    static void draw(GuiGraphicsExtractor graphics, int left, int top, int right, int bottom, double startX, double startZ,
                     long firstColumn, long firstRow, int cell, int blocks)
    {
        int wantColumns = Math.max(1, (right - left) / cell + 2), wantRows = Math.max(1, (bottom - top) / cell + 2);
        boolean fresh = false;
        if (texture == null || columns != wantColumns || rows != wantRows)
        {
            release();
            columns = wantColumns;
            rows = wantRows;
            // true: the image's memory starts cleared (see-through)
            texture = new DynamicTexture(() -> "Bibliomania Atlas full map", columns, rows, true);
            Minecraft.getInstance().getTextureManager().register(ID, texture);
            fresh = true;
        }
        boolean viewChanged = fresh || firstColumn != drawnColumn || firstRow != drawnRow || blocks != drawnBlocks;
        boolean tilesChanged = AtlasClientCache.version != drawnVersion && System.nanoTime() - paintedAt >= TILES_REPAINT_NANOS;
        if (viewChanged || tilesChanged)
        {
            NativeImage image = texture.getPixels();
            if (image == null) return;
            paint(image, firstColumn, firstRow, blocks);
            texture.upload();
            drawnColumn = firstColumn;
            drawnRow = firstRow;
            drawnBlocks = blocks;
            drawnVersion = AtlasClientCache.version;
            paintedAt = System.nanoTime();
        }
        // enableScissor: nothing drawn outside this rectangle until disableScissor (the part-cells past the edges)
        graphics.enableScissor(left, top, right, bottom);
        graphics.pose().pushMatrix();
        graphics.pose().translate((float) startX, (float) startZ);
        graphics.pose().scale(cell, cell);
        // The whole texture, one texel per cell (the pose scales cells up to `cell` pixels)
        graphics.blit(RenderPipelines.GUI_TEXTURED, ID, 0, 0, 0f, 0f, columns, rows, columns, rows);
        graphics.pose().popMatrix();
        graphics.disableScissor();
    }

    // Lets the texture go (the TextureManager closes it, freeing its GPU memory)
    static void release()
    {
        if (texture == null) return;
        Minecraft.getInstance().getTextureManager().release(ID);
        texture = null;
    }

    // Each texel: the packed colour of its cell's top-left block (0-3: not explored, see-through). The tile of the
    // chunk last read is kept, so a row of cells in one chunk is read from one map lookup.
    private static void paint(NativeImage image, long firstColumn, long firstRow, int blocks)
    {
        int lastChunkX = Integer.MIN_VALUE, lastChunkZ = Integer.MIN_VALUE;
        byte[] tile = null;
        for (int row = 0; row < rows; row++)
        {
            int z = (int) ((firstRow + row) * blocks);
            for (int column = 0; column < columns; column++)
            {
                int x = (int) ((firstColumn + column) * blocks);
                if ((x >> 4) != lastChunkX || (z >> 4) != lastChunkZ)
                {
                    lastChunkX = x >> 4;
                    lastChunkZ = z >> 4;
                    tile = AtlasClientCache.tile(lastChunkX, lastChunkZ);
                }
                int packed = tile == null ? 0 : tile[(z & 15) * 16 + (x & 15)] & 0xFF;
                // getColorFromPackedId: vanilla's (opaque) ARGB colour; setPixel takes ARGB
                image.setPixel(column, row, packed <= 3 ? 0 : MapColor.getColorFromPackedId(packed));
            }
        }
    }
}
