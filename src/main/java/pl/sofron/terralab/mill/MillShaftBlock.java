package pl.sofron.terralab.mill;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Fence-post profile, without horizontal fence connections. */
public final class MillShaftBlock extends Block implements net.minecraft.world.level.block.EntityBlock {
    @Override public MillRotor newBlockEntity(BlockPos pos, BlockState state) { return new MillRotor(pos, state); }

    private static final VoxelShape SHAPE = Block.box(6, 0, 6, 10, 16, 10);

    public MillShaftBlock(Properties properties) { super(properties); }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SHAPE;
    }
}
