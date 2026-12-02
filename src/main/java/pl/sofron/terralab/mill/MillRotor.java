package pl.sofron.terralab.mill;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public final class MillRotor extends BlockEntity {
    public MillRotor(BlockPos pos, BlockState state) { super(MillContent.ROTOR, pos, state); }
}
