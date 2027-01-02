package com.mowmaster.bibliomania.Blocks.Lectern;

import com.mowmaster.bibliomania.Blocks.Bookcase.HalfBookcaseBlock;
import com.mowmaster.mowlib.block.HorizontalFacing;
import com.mowmaster.mowlib.paging.PageArrows;
import com.mowmaster.mowlib.util.CBPixelBox;
import net.minecraft.core.Direction;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.List;
import java.util.Map;

// A half-depth Reading Lectern: the same lectern (the same block entity, so it does everything a Reading Lectern does)
// on a smaller desk in half the block: the back half (against a wall) or the front half (towards the reader), picked
// where it's placed, like a Half Bookcase (HalfBookcaseBlock#clickedFront). FRONT=false is the model as drawn
// (lectern_half, back half); FRONT=true is lectern_half_front, the same 8 px nearer the reader.
// The desk is 12 x 7.5 px, tipped 22.5 degrees like the full lectern's and as high. The page arrows are at its low edge
// as on the full lectern; the open book is drawn smaller (0.42 of a placed book, the full lectern's is 0.6) and behind
// them, so they stay in sight. All sizes below are as modelled facing north, in pixels, for the back half.
public class HalfReadingLecternBlock extends ReadingLecternBlock
{
    public static final BooleanProperty FRONT = HalfBookcaseBlock.FRONT;

    // Base, post, and the slanted desk as three steps rising away from the reader (about the model's surface)
    private static final List<CBPixelBox> BOXES = List.of(
            new CBPixelBox(3, 0, 9, 13, 2, 15),
            new CBPixelBox(5, 2, 10, 11, 10.6, 14),
            new CBPixelBox(1, 8.5, 8, 15, 11.2, 10.67),
            new CBPixelBox(1, 8.5, 10.67, 15, 12.3, 13.33),
            new CBPixelBox(1, 8.5, 13.33, 15, 13.4, 16));
    // The front half: everything 8 px nearer the reader (north as modelled)
    private static final double FRONT_SHIFT = -8;
    private static final Map<Direction, VoxelShape> BACK_SHAPES = new EnumMap<Direction, VoxelShape>(Direction.class);
    private static final Map<Direction, VoxelShape> FRONT_SHAPES = new EnumMap<Direction, VoxelShape>(Direction.class);
    static
    {
        for (Direction facing : Direction.Plane.HORIZONTAL)
        {
            int turns = HorizontalFacing.quarterTurns(facing);
            BACK_SHAPES.put(facing, CBPixelBox.union(BOXES.stream().map(box -> box.rotateY(turns)).toList()));
            FRONT_SHAPES.put(facing, CBPixelBox.union(BOXES.stream().map(box -> box.offset(0, 0, FRONT_SHIFT).rotateY(turns)).toList()));
        }
    }

    // The model's arrows are at z 8.5-10.4, x 2.5-4.5 and 11.5-13.5: click boxes a little bigger
    private static final PageArrows BACK_ARROWS = new PageArrows(
            new CBPixelBox(1.5, 0, 7.5, 5.5, 16, 10.6),
            new CBPixelBox(10.5, 0, 7.5, 14.5, 16, 10.6),
            true);
    // The open book's own arrows (MowLib PageArrows.BOOK_CORNERS, on the book drawn turned half round, at 0.42 and tipped,
    // its middle at z 13.1): x 4.4-5.7 and 10.3-11.6, z 10.6-11.7, half a pixel bigger each way. As on the full lectern
    // the back arrow ends up on the east, and they're checked before the lectern's own (which they touch).
    private static final PageArrows BACK_BOOK_ARROWS = new PageArrows(
            new CBPixelBox(9.8, 0, 10.1, 12.1, 16, 12.25),
            new CBPixelBox(3.9, 0, 10.1, 6.2, 16, 12.25),
            true);
    private static final PageArrows FRONT_ARROWS = shifted(BACK_ARROWS);
    private static final PageArrows FRONT_BOOK_ARROWS = shifted(BACK_BOOK_ARROWS);

    // The book's bottom middle 5.1 px behind the block's middle (z 13.1: its near edge just behind the arrows, its far
    // edge 0.2 px inside the back), 0.76 px over the desk as on the full lectern; the item over the desk's middle part
    private static final Desk BACK_DESK = new Desk(5.1f, 13.45f, 0.42f, 3f, 14.05f);
    private static final Desk FRONT_DESK = new Desk(5.1f + (float) FRONT_SHIFT, 13.45f, 0.42f, 3f + (float) FRONT_SHIFT, 14.05f);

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

    private static PageArrows shifted(PageArrows arrows)
    {
        return new PageArrows(arrows.back().offset(0, 0, FRONT_SHIFT), arrows.forward().offset(0, 0, FRONT_SHIFT), arrows.topOnly());
    }
}
