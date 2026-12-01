package pl.sofron.light.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.caffeinemc.mods.sodium.client.render.chunk.vertex.format.impl.CompactChunkVertex;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Sodium leaves two unused bits in each packed XYZ word. Preserve all position and material bits. */
@Mixin(value = CompactChunkVertex.class, remap = false)
abstract class SnowVertexMixin {
    @ModifyExpressionValue(method = "lambda$getEncoder$0", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/impl/CompactChunkVertex;packPositionHi(III)I"))
    private static int sofron$snowLow(int packed, long pointer, int material) {
        return packed | ((material >>> 8) & 3) << 30;
    }

    @ModifyExpressionValue(method = "lambda$getEncoder$0", at = @At(value = "INVOKE",
            target = "Lnet/caffeinemc/mods/sodium/client/render/chunk/vertex/format/impl/CompactChunkVertex;packPositionLo(III)I"))
    private static int sofron$snowHigh(int packed, long pointer, int material) {
        return packed | ((material >>> 10) & 1) << 30;
    }
}
