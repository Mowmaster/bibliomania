package com.mowmaster.bibliomania.ClientSide;

import com.mojang.blaze3d.platform.InputConstants;
import com.mowmaster.bibliomania.Atlas.AtlasClientCache;
import com.mowmaster.bibliomania.Atlas.AtlasData;
import com.mowmaster.bibliomania.Atlas.AtlasItem;
import com.mowmaster.bibliomania.Atlas.AtlasLayers;
import com.mowmaster.bibliomania.Atlas.AtlasPayloads;
import com.mowmaster.bibliomania.Atlas.AtlasUnlocks;
import com.mowmaster.bibliomania.BibliomaniaReferences;
import com.mowmaster.bibliomania.Items.DataComponentRegistry;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

// The Atlas's full map: right-click an Atlas while not looking at a block (AtlasItem#use). The explored ground of the
// dimension and layer you're in, as far as it goes, in the same colours as the HUD map (AtlasHud):
// - drag with the left mouse button to move round it; scroll to zoom (round the point under the mouse); Space goes back
//   to you
// - every marker of this dimension on it (drawn as on the HUD map, a little bigger); hover one for what it is, its
//   coordinates and how far away it is
// - the block under the mouse (x, z) and the layer shown, at the bottom
// It asks the server for every explored tile of the layer when it opens (AtlasPayloads.RequestAll): the server sends
// them a little each tick, nearest the view first (Atlas/AtlasStreams), so what's on screen fills in at once and the
// rest of the map grows in round it without a freeze. Moved far, it asks again round the new view (what's left is
// re-sorted); closed, it tells the server to stop (StopAll). The tiles go into the same client cache the HUD map uses
// (AtlasClientCache), so newly explored ground keeps appearing while it's open. The ground is drawn from one texture
// (AtlasScreenTexture). Doesn't pause the game (tiles keep arriving in single player).
public class AtlasScreen extends Screen
{
    private static final String KEY = "screen." + BibliomaniaReferences.MODID + ".atlas.";
    private static final int BACKDROP = 0xC0000000;
    private static final int BORDER = 0xFF6B4E2A;
    private static final int PAPER = 0xFFD8C7A1;
    private static final int INK = 0xFF3A2A1A;
    // Gaps round the map: the title above it, the coordinates and help under it
    private static final int SIDE = 10, TOP = 22, BOTTOM = 22;
    // Zoom levels: {GUI pixels per map cell, blocks per map cell}
    private static final int[][] LEVELS = {{8, 1}, {4, 1}, {2, 1}, {2, 2}, {2, 4}, {2, 8}, {2, 16}};
    // Markers are drawn this much bigger than on the HUD map; the mouse is "on" one within HOVER pixels of it
    private static final float MARKER_SCALE = 1.5f;
    private static final int HOVER = 7;
    // Moving the view this many chunks from where the tiles were last asked for asks again round the new view
    private static final int RECENTER = 8;

    private final ItemStack opened;
    private final @Nullable UUID id;
    // The block at the middle of the map (doubles, so dragging moves it smoothly)
    private double centerX, centerZ;
    private int level;
    private boolean dragging;
    // Where (chunk) and in which layer the tiles were last asked for
    private int requestedChunkX, requestedChunkZ, requestedLayer;

    public AtlasScreen(ItemStack atlas)
    {
        super(Component.translatable("item." + BibliomaniaReferences.MODID + ".atlas"));
        this.opened = atlas;
        this.id = atlas.get(DataComponentRegistry.BOOK_ID.get());
        LocalPlayer player = Minecraft.getInstance().player;
        if (player != null)
        {
            centerX = player.getX();
            centerZ = player.getZ();
        }
        // Start at the Atlas's own zoom (1, 2, 4 or 8 blocks per pixel -> levels 2 to 5)
        level = Mth.clamp(2 + AtlasItem.data(atlas).zoom(), 0, LEVELS.length - 1);
    }

    @Override
    protected void init()
    {
        super.init();
        // Every explored tile of this layer, nearest the view first (init runs again on a resize: asking again only
        // re-sorts what's still to come)
        request();
    }

    // Asks for the layer's tiles round the view's middle (or re-centres the stream already going)
    private void request()
    {
        if (id == null) return;
        requestedChunkX = (int) Math.floor(centerX) >> 4;
        requestedChunkZ = (int) Math.floor(centerZ) >> 4;
        requestedLayer = AtlasClientCache.layer;
        ClientPacketDistributor.sendToServer(new AtlasPayloads.RequestAll(id, requestedChunkX, requestedChunkZ));
    }

    // Each client tick: ask again if the view moved far, or the player's layer changed (the server sent the new layer)
    @Override
    public void tick()
    {
        super.tick();
        if (id == null) return;
        int chunkX = (int) Math.floor(centerX) >> 4, chunkZ = (int) Math.floor(centerZ) >> 4;
        if (Math.abs(chunkX - requestedChunkX) >= RECENTER || Math.abs(chunkZ - requestedChunkZ) >= RECENTER
                || AtlasClientCache.layer != requestedLayer) request();
    }

    // Closed (or replaced by another screen): the server stops sending, and the ground's texture is let go
    @Override
    public void removed()
    {
        super.removed();
        if (id != null) ClientPacketDistributor.sendToServer(new AtlasPayloads.StopAll(id));
        AtlasScreenTexture.release();
    }

    // The Atlas as it is now (markers change while it's open): the carried one with the same id, else the opened stack
    private ItemStack atlas()
    {
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null || id == null) return opened;
        ItemStack carried = AtlasItem.find(player, id);
        return carried.isEmpty() ? opened : carried;
    }

    // ---- The map's area and coordinates ----

    private int left() { return SIDE; }
    private int top() { return TOP; }
    private int right() { return width - SIDE; }
    private int bottom() { return height - BOTTOM; }

    private int cell() { return LEVELS[level][0]; }
    private int blocks() { return LEVELS[level][1]; }

    // The block x / z at the map's left / top edge
    private double westEdge() { return centerX - (right() - left()) / 2.0 / cell() * blocks(); }
    private double northEdge() { return centerZ - (bottom() - top()) / 2.0 / cell() * blocks(); }

    // Screen position of a block coordinate (its middle) and back
    private double screenX(double blockX) { return left() + (blockX - westEdge()) / blocks() * cell(); }
    private double screenZ(double blockZ) { return top() + (blockZ - northEdge()) / blocks() * cell(); }
    private double blockX(double screenX) { return westEdge() + (screenX - left()) / cell() * blocks(); }
    private double blockZ(double screenY) { return northEdge() + (screenY - top()) / cell() * blocks(); }

    private boolean inMap(double x, double y)
    {
        return x >= left() && x < right() && y >= top() && y < bottom();
    }

    // ---- Drawing ----

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)
    {
        super.extractBackground(graphics, mouseX, mouseY, partialTick);
        graphics.fill(0, 0, width, height, BACKDROP);
        graphics.fill(left() - 2, top() - 2, right() + 2, bottom() + 2, BORDER);
        graphics.fill(left(), top(), right(), bottom(), PAPER);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick)
    {
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
        LocalPlayer player = Minecraft.getInstance().player;
        if (player == null) return;
        AtlasData data = AtlasItem.data(atlas());
        boolean showing = id != null && id.equals(AtlasClientCache.atlas) && player.level().dimension().equals(AtlasClientCache.dimension);
        boolean unlocked = AtlasUnlocks.unlocked(data, player.level().dimension(), AtlasClientCache.layer);

        if (showing && unlocked) drawGround(graphics);
        List<AtlasData.Marker> shown = drawMarkers(graphics, data, player);
        // You: a white dot with a dark edge
        int px = (int) Math.floor(screenX(player.getX())), pz = (int) Math.floor(screenZ(player.getZ()));
        if (inMap(px, pz))
        {
            graphics.fill(px - 3, pz - 3, px + 3, pz + 3, 0xFF000000);
            graphics.fill(px - 2, pz - 2, px + 2, pz + 2, 0xFFFFFFFF);
        }
        if (!unlocked) centered(graphics, Component.translatable(KEY + "locked"), (top() + bottom()) / 2 - 4, INK);

        // The title, and under the map: the block under the mouse, which layer, and how to use it
        centered(graphics, title, 7, 0xFFFFFFFF);
        Component layer = AtlasClientCache.layer == AtlasLayers.SURFACE
                ? Component.translatable(KEY + "surface")
                : Component.translatable(KEY + "slice", AtlasLayers.bottom(AtlasClientCache.layer),
                        AtlasLayers.bottom(AtlasClientCache.layer) + AtlasLayers.SLICE - 1);
        Component footer = inMap(mouseX, mouseY)
                ? Component.translatable(KEY + "position", (int) Math.floor(blockX(mouseX)), (int) Math.floor(blockZ(mouseY)), layer)
                : layer;
        graphics.text(font, footer.getVisualOrderText(), left(), bottom() + 6, 0xFFFFFFFF, true);
        Component help = Component.translatable(KEY + "help");
        graphics.text(font, help.getVisualOrderText(), right() - font.width(help), bottom() + 6, 0xFFAAAAAA, true);

        if (!dragging) hover(graphics, shown, player, mouseX, mouseY);
    }

    // The ground: one texture of the cells in view (AtlasScreenTexture). The first cell column / row is the one the
    // map's west / north edge falls in, drawn from just outside the edge (the scissor cuts it to the map).
    private void drawGround(GuiGraphicsExtractor graphics)
    {
        int cell = cell(), blocks = blocks();
        long firstColumn = (long) Math.floor(westEdge() / blocks);
        long firstRow = (long) Math.floor(northEdge() / blocks);
        double startX = screenX(firstColumn * blocks), startZ = screenZ(firstRow * blocks);
        AtlasScreenTexture.draw(graphics, left(), top(), right(), bottom(), startX, startZ, firstColumn, firstRow, cell, blocks);
    }

    // This dimension's markers that are on the map; returns them (for the hover tooltip)
    private List<AtlasData.Marker> drawMarkers(GuiGraphicsExtractor graphics, AtlasData data, LocalPlayer player)
    {
        List<AtlasData.Marker> shown = new ArrayList<>();
        for (AtlasData.Marker marker : data.markers())
        {
            if (!marker.dimension().equals(player.level().dimension())) continue;
            double x = screenX(marker.pos().getX() + 0.5), z = screenZ(marker.pos().getZ() + 0.5);
            if (!inMap(x, z)) continue;
            shown.add(marker);
            // Drawn round (0, 0), then moved to its spot and scaled up (pose: the GUI's 2D transform stack)
            graphics.pose().pushMatrix();
            graphics.pose().translate((float) x, (float) z);
            graphics.pose().scale(MARKER_SCALE, MARKER_SCALE);
            AtlasHud.drawMarker(graphics, font, marker, 0, 0);
            graphics.pose().popMatrix();
        }
        return shown;
    }

    // The marker nearest the mouse (within HOVER pixels): what it is, where, how far
    private void hover(GuiGraphicsExtractor graphics, List<AtlasData.Marker> shown, LocalPlayer player, int mouseX, int mouseY)
    {
        AtlasData.Marker nearest = null;
        double best = HOVER * HOVER;
        for (AtlasData.Marker marker : shown)
        {
            double dx = screenX(marker.pos().getX() + 0.5) - mouseX, dz = screenZ(marker.pos().getZ() + 0.5) - mouseY;
            double distance = dx * dx + dz * dz;
            if (distance <= best)
            {
                best = distance;
                nearest = marker;
            }
        }
        if (nearest == null) return;
        List<FormattedCharSequence> lines = new ArrayList<>();
        for (Component line : describe(nearest, player)) lines.add(line.getVisualOrderText());
        // setTooltipForNextFrame: drawn on top of everything once this frame is done (the list form: several lines)
        graphics.setTooltipForNextFrame(font, lines, mouseX, mouseY);
    }

    // A marker's tooltip: its name (a banner's own name, else what it is), its coordinates, its distance, its kind
    private static List<Component> describe(AtlasData.Marker marker, LocalPlayer player)
    {
        List<Component> lines = new ArrayList<>();
        Component name = switch (marker.kind())
        {
            case POINT -> new ItemStack(marker.icon()).getHoverName();
            case BANNER -> marker.name().orElse(Component.translatable(KEY + "banner"));
            case LODESTONE -> Component.translatable(KEY + "lodestone");
        };
        lines.add(name.copy().withStyle(ChatFormatting.WHITE));
        lines.add(Component.translatable(KEY + "coordinates", marker.pos().getX(), marker.pos().getY(), marker.pos().getZ())
                .withStyle(ChatFormatting.GRAY));
        int distance = (int) Math.round(Math.sqrt(marker.pos().distToCenterSqr(player.position())));
        lines.add(Component.translatable(KEY + "distance", distance).withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(KEY + "kind." + marker.kind().name().toLowerCase()).withStyle(ChatFormatting.DARK_GRAY));
        return lines;
    }

    private void centered(GuiGraphicsExtractor graphics, Component text, int y, int color)
    {
        graphics.text(font, text.getVisualOrderText(), (width - font.width(text)) / 2, y, color, color != INK);
    }

    // ---- Input ----

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick)
    {
        // Left button (0) on the map: start dragging it
        if (event.button() == InputConstants.MOUSE_BUTTON_LEFT && inMap(event.x(), event.y()))
        {
            dragging = true;
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dragX, double dragY)
    {
        if (dragging)
        {
            // The ground follows the mouse: the middle moves the other way, in blocks
            centerX -= dragX / cell() * blocks();
            centerZ -= dragY / cell() * blocks();
            return true;
        }
        return super.mouseDragged(event, dragX, dragY);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event)
    {
        dragging = false;
        return super.mouseReleased(event);
    }

    // Zoom round the point under the mouse: it stays under the mouse
    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY)
    {
        if (scrollY == 0 || !inMap(mouseX, mouseY)) return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
        double beforeX = blockX(mouseX), beforeZ = blockZ(mouseY);
        // Scrolling up zooms in (fewer blocks per pixel: a lower level)
        level = Mth.clamp(level + (scrollY > 0 ? -1 : 1), 0, LEVELS.length - 1);
        centerX += beforeX - blockX(mouseX);
        centerZ += beforeZ - blockZ(mouseY);
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event)
    {
        if (event.key() == InputConstants.KEY_SPACE)
        {
            LocalPlayer player = Minecraft.getInstance().player;
            if (player != null)
            {
                centerX = player.getX();
                centerZ = player.getZ();
            }
            return true;
        }
        return super.keyPressed(event);
    }

    @Override
    public boolean isPauseScreen()
    {
        return false;
    }
}
