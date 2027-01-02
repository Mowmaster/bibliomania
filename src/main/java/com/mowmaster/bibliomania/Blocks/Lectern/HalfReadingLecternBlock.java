package com.mowmaster.bibliomania.Blocks.Lectern;

import com.mowmaster.bibliomania.Blocks.Bookcase.HalfBookcaseBlock;
import com.mowmaster.mowlib.block.HorizontalFacing;
import com.mowmaster.mowlib.paging.PageArrows;
import com.mowmaster.mowlib.util.CBPixelBox;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;

// The Half Reading Lectern: a Reading Lectern as a screen in half a block (the same block entity, so it does everything
// a Reading Lectern does). A case in the back half of the block, its front on the block's middle like a Card Catalog's,
// so it sits flush in a wall of catalogs; or in the front half (FRONT), flush with the face of a wall of full blocks.
// Picked where it's placed, like a Half Bookcase (HalfBookcaseBlock#clickedFront): a wall or the far half of the
// floor clicked is the back.
// Its front (as modelled facing north, back half, in pixels): a 1 px frame, a sill 4 px high along the bottom with the
// page arrows at its corners (back on the reader's left, pointing left), and the board between them, 0.5 px back, where
// the open page is drawn (a page's item flat, like a framed item; a whole book standing upright, facing the reader).
// Right-clicks on the board go to an open whole book (as the full lectern's desk); on the sill (or anywhere below
// the board) whatever's held is stored, as on the full lectern's pillar.
// FRONT=false is the model as drawn (lectern_half); FRONT=true is lectern_half_front, the same 8 px nearer the reader.
public class HalfReadingLecternBlock extends ReadingLecternBlock
{
    public static final BooleanProperty FRONT = HalfBookcaseBlock.FRONT;

    // The front's plane (z 8), the board's top of the sill (y 4)
    private static final double FACE = 8;
    private static final double SILL_TOP = 4;
    // The front half: everything 8 px nearer the reader (north as modelled)
    private static final double FRONT_SHIFT = -8;

    private static final CBPixelBox CASE = new CBPixelBox(0, 0, FACE, 16, 16, 16);
    private static final Map<Direction, VoxelShape> BACK_SHAPES = new EnumMap<Direction, VoxelShape>(Direction.class);
    private static final Map<Direction, VoxelShape> FRONT_SHAPES = new EnumMap<Direction, VoxelShape>(Direction.class);
    static
    {
        for (Direction facing : Direction.Plane.HORIZONTAL)
        {
            int turns = HorizontalFacing.quarterTurns(facing);
            BACK_SHAPES.put(facing, CASE.rotateY(turns).toShape());
            FRONT_SHAPES.put(facing, CASE.offset(0, 0, FRONT_SHIFT).rotateY(turns).toShape());
        }
    }

    // The sill's arrows (x 12-15 and 1-4, y 0.5-3.5, on the front): click boxes round them, on the front face only
    // (a thin slab either side of it; topOnly false: they're on a side face, not the top). Seen from the front (the
    // reader at the north) east is the left: back there.
    private static final PageArrows BACK_ARROWS = new PageArrows(
            new CBPixelBox(11.5, 0, FACE - 0.5, 15.5, SILL_TOP, FACE + 1),
            new CBPixelBox(0.5, 0, FACE - 0.5, 4.5, SILL_TOP, FACE + 1),
            false);
    // The open book's own arrows (MowLib PageArrows.BOOK_CORNERS, on the book drawn upright at 0.5 round its middle at
    // y 9.5): at its bottom corners, x 10.75-12.25 (back) and 3.75-5.25, y 6.25-7.75; half a pixel bigger each way.
    // Checked before the sill's arrows.
    private static final PageArrows BACK_BOOK_ARROWS = new PageArrows(
            new CBPixelBox(10.25, 5.75, FACE - 0.5, 12.75, 8.25, FACE + 1),
            new CBPixelBox(3.25, 5.75, FACE - 0.5, 5.75, 8.25, FACE + 1),
            false);
    private static final PageArrows FRONT_ARROWS = shifted(BACK_ARROWS);
    private static final PageArrows FRONT_BOOK_ARROWS = shifted(BACK_BOOK_ARROWS);

    // The board is x 1-15, y 4-15 at z 8.5: the book's back 0.1 px off it (its middle at y 9.5, 0.5 of a placed book:
    // 13.75 x 7 px), the item flat 0.4 px in front of it, 10 px across (ClientSide/ReadingLecternRenderer)
    private static final Desk BACK_DESK = new Desk(0.4f, 9.5f, 0.5f, 0.1f, 9.5f, true);
    private static final Desk FRONT_DESK = new Desk(0.4f + (float) FRONT_SHIFT, 9.5f, 0.5f, 0.1f + (float) FRONT_SHIFT, 9.5f, true);

    public HalfReadingLecternBlock(Properties properties)
    {
        super(properties);
        registerDefaultState(defaultBlockState().setValue(FRONT, false));
    }

    // Runs inside the Block constructor (before this class's fields exist), so it only adds the property
    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder)
    {
        super.createBlockStateDefinition(builder);
        builder.add(FRONT);
    }

    // Facing the player as a Reading Lectern does; front or back by where the click landed
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context)
    {
        BlockState state = super.getStateForPlacement(context);
        if (state == null) return null;
        return state.setValue(FRONT, HalfBookcaseBlock.clickedFront(context, state.getValue(FACING)));
    }

    @Override
    protected VoxelShape shape(BlockState state)
    {
        return (state.getValue(FRONT) ? FRONT_SHAPES : BACK_SHAPES).get(state.getValue(FACING));
    }

    @Override
    protected PageArrows pageArrows(BlockState state)
    {
        return state.getValue(FRONT) ? FRONT_ARROWS : BACK_ARROWS;
    }

    @Override
    protected PageArrows bookArrows(BlockState state)
    {
        return state.getValue(FRONT) ? FRONT_BOOK_ARROWS : BACK_BOOK_ARROWS;
    }

    @Override
    public Desk desk(BlockState state)
    {
        return state.getValue(FRONT) ? FRONT_DESK : BACK_DESK;
    }

    // The board (above the sill) is the desk; the sill stores
    @Override
    protected boolean onDesk(BlockState state, BlockPos pos, BlockHitResult hit)
    {
        return (hit.getLocation().y - pos.getY()) * 16 >= SILL_TOP;
    }

    private static PageArrows shifted(PageArrows arrows)
    {
        return new PageArrows(arrows.back().offset(0, 0, FRONT_SHIFT), arrows.forward().offset(0, 0, FRONT_SHIFT), arrows.topOnly());
    }
}
