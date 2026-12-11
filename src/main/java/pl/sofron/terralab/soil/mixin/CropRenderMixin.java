package pl.sofron.terralab.soil.mixin;

import pl.sofron.terralab.soil.*;
import pl.sofron.terralab.trees.SnowPlantTint;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import net.minecraft.client.renderer.block.*;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;

@Mixin(ModelBlockRenderer.class)
abstract class CropRenderMixin {
    @ModifyVariable(method = "tesselateBlock", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private BlockStateModel sofron$snowyGround(BlockStateModel original, BlockQuadOutput output, float x, float y,
                                               float z, BlockAndTintGetter level, BlockPos pos, BlockState state,
                                               BlockStateModel model, long seed) {
        return SnowPlantTint.groundModel(original, level, pos, state);
    }

    @ModifyVariable(method = "tesselateBlock", at = @At("HEAD"), argsOnly = true, ordinal = 1)
    private float lowerCrop(float value, BlockQuadOutput output, float x, float y, float z, BlockAndTintGetter level,
                            BlockPos pos, BlockState state, BlockStateModel model, long seed) {
        return SoilGeometry.lowerOnSupport(state, level, pos) ? value - .5f : value;
    }

    @Inject(method = "tesselateBlock", at = @At("RETURN"))
    private void sofron$plantSnow(BlockQuadOutput output, float x, float y, float z, BlockAndTintGetter level,
                                  BlockPos pos, BlockState state, BlockStateModel model, long seed, CallbackInfo ci) {
        if (!SnowPlantTint.plant(state) || SnowPlantTint.upper(state)) return;
        int layers = SnowPlantTint.cover(level, pos, state).layers();
        if (layers == 0) return;
        var snow = SnowPlantTint.snow(layers);
        var snowModel = Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(snow);
        ((ModelBlockRenderer)(Object)this).tesselateBlock(output, x, y, z, level, pos, snow, snowModel, snow.getSeed(pos));
    }

    @Inject(method = "computeTintColor", at = @At("RETURN"), cancellable = true)
    private void sofron$frostGrass(BlockAndTintGetter level, BlockState state, BlockPos pos, int tintIndex,
                                    CallbackInfoReturnable<Integer> cir) {
        if (SnowPlantTint.foliage(state)) {
            int steps = SnowPlantTint.cover(level, pos, state).steps();
            if (steps > 0) cir.setReturnValue(SnowPlantTint.blend(cir.getReturnValueI(), steps));
        }
    }
}
