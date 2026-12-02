package pl.sofron.terralab.garden;

import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.*;

final class PanelBlock extends Block {
    static final EnumProperty<Direction> FACING=BlockStateProperties.HORIZONTAL_FACING;
    static final BooleanProperty OPEN=BlockStateProperties.OPEN, SECOND=BooleanProperty.create("second");
    private final boolean paired;
    PanelBlock(Properties p,boolean paired) { super(p); this.paired=paired; registerDefaultState(defaultBlockState().setValue(FACING,Direction.NORTH).setValue(OPEN,false).setValue(SECOND,false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { b.add(FACING,OPEN,SECOND); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var facing=c.getHorizontalDirection().getOpposite();
        if(paired && !c.getLevel().getBlockState(c.getClickedPos().relative(facing.getClockWise())).canBeReplaced(c)) return null;
        return defaultBlockState().setValue(FACING,facing);
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState s,LivingEntity entity,ItemStack stack) {
        if(paired) level.setBlockAndUpdate(pos.relative(s.getValue(FACING).getClockWise()),s.setValue(SECOND,true));
    }
    private Direction partner(BlockState s) { return s.getValue(SECOND)?s.getValue(FACING).getCounterClockWise():s.getValue(FACING).getClockWise(); }
    @Override protected BlockState updateShape(BlockState s,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,BlockPos adj,BlockState other,RandomSource random) {
        if(paired && side==partner(s) && !(other.is(this)&&other.getValue(FACING)==s.getValue(FACING)&&other.getValue(SECOND)!=s.getValue(SECOND))) return Blocks.AIR.defaultBlockState();
        return s;
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if(!paired) return InteractionResult.PASS;
        var adj=pos.relative(partner(s));var other=level.getBlockState(adj);
        if(!level.isClientSide() && other.is(this)) {
            boolean open=!s.getValue(OPEN);
            if(open && (!level.isEmptyBlock(pos.above())||!level.isEmptyBlock(adj.above()))) return InteractionResult.SUCCESS;
            level.setBlockAndUpdate(pos,s.setValue(OPEN,open));level.setBlockAndUpdate(adj,other.setValue(OPEN,open));
        }
        return InteractionResult.SUCCESS;
    }
    static VoxelShape shape(Direction facing,int y,int slide) {
        int x=facing.getClockWise().getStepX()*slide,z=facing.getClockWise().getStepZ()*slide;
        return facing.getAxis()==Direction.Axis.Z ? Block.box(x,y,7+z,16+x,16+y,9+z) : Block.box(7+x,y,z,9+x,16+y,16+z);
    }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter l,BlockPos p,CollisionContext c) { return shape(s.getValue(FACING),s.getValue(OPEN)?8:0,0); }
}
