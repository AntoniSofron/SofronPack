package pl.sofron.terralab.garden;

import net.minecraft.core.*;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.phys.shapes.*;

final class SlidingDoor extends DoorBlock {
    private static final BlockSetType WASHI = new BlockSetType("sofronpack:washi", true, true, true,
            BlockSetType.PressurePlateSensitivity.EVERYTHING, SoundType.WOOL,
            SoundType.WOOL.getPlaceSound(), SoundType.WOOL.getHitSound(),
            BlockSetType.OAK.trapdoorClose(), BlockSetType.OAK.trapdoorOpen(),
            BlockSetType.OAK.pressurePlateClickOff(), BlockSetType.OAK.pressurePlateClickOn(),
            BlockSetType.OAK.buttonClickOff(), BlockSetType.OAK.buttonClickOn());

    SlidingDoor(Properties p) { super(WASHI,p); }
    @Override protected VoxelShape getShape(BlockState s,BlockGetter world,BlockPos pos,CollisionContext ctx) {
        int slide = s.getValue(HINGE) == DoorHingeSide.RIGHT ? 14 : -14;
        return PanelBlock.shape(s.getValue(FACING), 0, s.getValue(OPEN) ? slide : 0);
    }
}
