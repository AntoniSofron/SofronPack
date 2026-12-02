package pl.sofron.terralab.garden;

import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

final class SlidingDoor extends DoorBlock {
    SlidingDoor(Properties p) { super(BlockSetType.OAK,p); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        return PanelBlock.shape(s.getValue(FACING),0,s.getValue(OPEN)?14:0);
    }
}
