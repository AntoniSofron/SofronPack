package pl.sofron.extended.mixin;

import com.mojang.blaze3d.pipeline.PipelineCache;
import java.util.stream.Stream;
import net.minecraft.client.renderer.RenderPassLayouts;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import pl.sofron.extended.client.ExtendedVoxelPipeline;

@Mixin(RenderPipelines.class)
public abstract class ExtendedVoxelPipelineMixin {
    @Inject(method = "dynamicPipelinesToPrecompile", at = @At("RETURN"), cancellable = true)
    private static void sofron$includeVoxelTerrain(CallbackInfoReturnable<Stream<PipelineCache.Key>> result) {
        var terrain = new PipelineCache.Key(ExtendedVoxelPipeline.TERRAIN, RenderPassLayouts.COLOR_DEPTH.subpass(0));
        result.setReturnValue(Stream.concat(result.getReturnValue(), Stream.of(terrain)));
    }
}
