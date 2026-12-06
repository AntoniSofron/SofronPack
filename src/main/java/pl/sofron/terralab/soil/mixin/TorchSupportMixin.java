package pl.sofron.terralab.soil.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseTorchBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(BaseTorchBlock.class)
abstract class TorchSupportMixin {
    @Inject(method = "canSurvive", at = @At("RETURN"), cancellable = true)
    private void allowSlabSupport(BlockState state, LevelReader level, BlockPos pos,
                                  CallbackInfoReturnable<Boolean> result) {
        if (!result.getReturnValueZ() && level.getBlockState(pos.below()).hasProperty(SlabBlock.TYPE))
            result.setReturnValue(true);
    }
}
