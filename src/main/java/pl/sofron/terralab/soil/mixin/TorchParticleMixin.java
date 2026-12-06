package pl.sofron.terralab.soil.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RedstoneTorchBlock;
import net.minecraft.world.level.block.TorchBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;
import pl.sofron.terralab.soil.SoilGeometry;

@Mixin({TorchBlock.class, RedstoneTorchBlock.class})
abstract class TorchParticleMixin {
    @ModifyConstant(method = "animateTick", constant = @Constant(doubleValue = 0.7))
    private double lowerParticleHeight(double height, BlockState state, Level level, BlockPos pos, RandomSource random) {
        return SoilGeometry.isBottomSlab(level.getBlockState(pos.below())) ? height - 0.5 : height;
    }
}
