package pl.sofron.terralab.garden;

import net.minecraft.core.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.*;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.BlockHitResult;

final class TallDoor extends DoorBlock {
    static final BooleanProperty CAP = BooleanProperty.create("cap");
    TallDoor(BlockSetType type, Properties p) { super(type,p); registerDefaultState(defaultBlockState().setValue(CAP,false)); }
    @Override protected void createBlockStateDefinition(StateDefinition.Builder<Block,BlockState> b) { super.createBlockStateDefinition(b); b.add(CAP); }
    @Override public BlockState getStateForPlacement(BlockPlaceContext c) {
        var top = c.getClickedPos().above(2);
        return top.getY() <= c.getLevel().getMaxY() && c.getLevel().getBlockState(top).canBeReplaced(c) ? super.getStateForPlacement(c) : null;
    }
    @Override public void setPlacedBy(Level level,BlockPos pos,BlockState s,LivingEntity entity,ItemStack stack) {
        level.setBlock(pos.above(2),s.setValue(HALF,DoubleBlockHalf.UPPER).setValue(CAP,true),18);
        super.setPlacedBy(level,pos,s,entity,stack);
    }
    @Override protected BlockState updateShape(BlockState s,LevelReader level,ScheduledTickAccess ticks,BlockPos pos,Direction side,BlockPos adj,BlockState other,RandomSource random) {
        if(s.getValue(CAP)) {
            if(side!=Direction.DOWN) return s;
            return other.is(this) && !other.getValue(CAP) && other.getValue(HALF)==DoubleBlockHalf.UPPER ? other.setValue(CAP,true) : Blocks.AIR.defaultBlockState();
        }
        if(s.getValue(HALF)==DoubleBlockHalf.UPPER && side==Direction.UP && !(other.is(this)&&other.getValue(CAP))) return Blocks.AIR.defaultBlockState();
        return super.updateShape(s,level,ticks,pos,side,adj,other,random);
    }
    @Override protected InteractionResult useWithoutItem(BlockState s,Level level,BlockPos pos,Player player,BlockHitResult hit) {
        if(s.getValue(CAP)) { pos=pos.below(2); s=level.getBlockState(pos); if(!s.is(this)) return InteractionResult.PASS; }
        return super.useWithoutItem(s,level,pos,player,hit);
    }
    @Override protected void neighborChanged(BlockState s,Level level,BlockPos pos,Block block,net.minecraft.world.level.redstone.Orientation orientation,boolean moved) {
        BlockPos base = pos.below(s.getValue(CAP)?2:s.getValue(HALF)==DoubleBlockHalf.UPPER?1:0);
        var lower=level.getBlockState(base);
        if(!lower.is(this)) return;
        boolean powered=level.hasNeighborSignal(base)||level.hasNeighborSignal(base.above())||level.hasNeighborSignal(base.above(2));
        if(powered!=lower.getValue(POWERED)) level.setBlockAndUpdate(base,lower.setValue(POWERED,powered).setValue(OPEN,powered));
    }
}
