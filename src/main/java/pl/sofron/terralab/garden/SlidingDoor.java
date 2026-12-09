package pl.sofron.terralab.garden;

import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

final class SlidingDoor extends DoorBlock {
    private static final BlockSetType WASHI = new BlockSetType(true, true, true,
            BlockSetType.PressurePlateSensitivity.EVERYTHING, net.minecraft.world.level.block.sounds.BlockSoundSets.WOOL,
            net.minecraft.sounds.SoundEvents.WOOL.placeSound().orElseThrow().value(), net.minecraft.sounds.SoundEvents.WOOL.hitSound().orElseThrow().value(),
            BlockSetType.DEFAULT_WOOD.trapdoorClose(), BlockSetType.DEFAULT_WOOD.trapdoorOpen(),
            BlockSetType.DEFAULT_WOOD.pressurePlateClickOff(), BlockSetType.DEFAULT_WOOD.pressurePlateClickOn(),
            BlockSetType.DEFAULT_WOOD.buttonClickOff(), BlockSetType.DEFAULT_WOOD.buttonClickOn());

    SlidingDoor(Properties p) { super(WASHI,p); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        int slide = s.getValue(HINGE) == DoorHingeSide.RIGHT ? 14 : -14;
        return PanelBlock.shape(s.getValue(FACING), 0, s.getValue(OPEN) ? slide : 0);
    }
}
