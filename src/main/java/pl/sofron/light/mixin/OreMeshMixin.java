package pl.sofron.light.mixin;

import net.caffeinemc.mods.sodium.client.render.chunk.compile.pipeline.BlockRenderer;
import net.caffeinemc.mods.sodium.client.render.chunk.compile.buffers.ChunkModelBuilder;
import net.caffeinemc.mods.sodium.client.render.chunk.terrain.material.Material;
import net.caffeinemc.mods.sodium.client.render.model.AbstractBlockRenderContext;
import net.caffeinemc.mods.sodium.client.render.model.MutableQuadViewImpl;
import net.caffeinemc.mods.sodium.client.render.texture.SpriteFinderCache;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.sofron.light.runtime.LeafDetailRange;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import pl.sofron.light.emissive.OreMasks;
import pl.sofron.terralab.trees.SnowLeafTint;

@Mixin(value = BlockRenderer.class, remap = false)
abstract class OreMeshMixin extends AbstractBlockRenderContext {
    @org.spongepowered.asm.mixin.Shadow @org.spongepowered.asm.mixin.Final private org.joml.Vector3f posOffset;

    @Inject(method = "renderModel", at = @At(value = "INVOKE",
            target = "Lorg/joml/Vector3f;set(FFF)Lorg/joml/Vector3f;", shift = At.Shift.AFTER))
    private void sofron$lowerPlant(net.minecraft.client.renderer.block.dispatch.BlockStateModel model,
                                   net.minecraft.world.level.block.state.BlockState plant, net.minecraft.core.BlockPos plantPos,
                                   net.minecraft.core.BlockPos origin, CallbackInfo ci) {
        if (pl.sofron.terralab.soil.SoilGeometry.lowerOnSupport(plant, level, plantPos)) posOffset.y -= 0.5f;
    }

    @Unique private boolean sofron$checkSection, sofron$distant, sofron$omitted;
    @Unique private boolean sofron$topLeaves, sofron$bottomLeaves;
    @Unique private OreMasks sofron$atlas;
    @Unique private long sofron$lastOre, sofron$lastLeaf;
    @Unique private int sofron$snowBits;

    @Inject(method = "prepare", at = @At("RETURN"))
    private void sofron$newMesh(CallbackInfo ci) {
        sofron$atlas = OreMasks.current();
        var config = pl.sofron.extended.ExtendedWorldConfig.get();
        sofron$topLeaves = config.topLeaves;
        sofron$bottomLeaves = config.bottomLeaves;
        sofron$checkSection = !sofron$atlas.leafDetails().isEmpty() && (sofron$topLeaves || sofron$bottomLeaves);
        sofron$distant = false;
        sofron$omitted = false;
        sofron$lastOre = Long.MIN_VALUE;
        sofron$lastLeaf = Long.MIN_VALUE;
    }

    @Inject(method = "processQuad", at = @At("HEAD"), cancellable = true)
    private void sofron$skipDistantDetail(MutableQuadViewImpl quad, CallbackInfo ci) {
        if (sofron$checkSection) {
            sofron$checkSection = false;
            sofron$distant = LeafDetailRange.distant(((LevelSliceAccessor)(Object)slice).sofron$level(), pos);
        }
        if (!sofron$distant && sofron$topLeaves && sofron$bottomLeaves) return;
        var sprite = quad.sprite(SpriteFinderCache.forBlockAtlas());
        var side = sprite == null ? null : sofron$atlas.leafDetails().get(sprite);
        if (side != null) {
            if (side == OreMasks.LeafSide.TOP ? !sofron$topLeaves : !sofron$bottomLeaves) {
                ci.cancel();
                return;
            }
            if (!sofron$distant) return;
            if (!sofron$omitted) {
                sofron$distant = LeafDetailRange.register(((LevelSliceAccessor)(Object)slice).sofron$level(), pos);
                sofron$omitted = sofron$distant;
            }
            if (sofron$omitted) ci.cancel();
        }
    }

    @Redirect(method = "bufferQuad", at = @At(value = "INVOKE", target =
        "Lnet/caffeinemc/mods/sodium/client/render/chunk/terrain/material/Material;bits()I"))
    private int sofron$oreFaceLight(Material material, MutableQuadViewImpl quad, float[] ao, Material original) {
        int bits = material.bits();
        if (SnowLeafTint.eligible(state)) {
            long key = pos.asLong();
            if (sofron$lastLeaf != key) {
                sofron$lastLeaf = key;
                sofron$snowBits = Math.max(0, SnowLeafTint.steps(level, pos) - 4) << 8;
            }
            bits |= sofron$snowBits;
        }
        var base = quad.sprite(SpriteFinderCache.forBlockAtlas());
        if (base == null) return bits;
        var atlas = sofron$atlas;
        if (atlas.leafDetails().containsKey(base)) {
            return bits | 0x80 | ((pos.getX() & 3) << 3) | ((pos.getZ() & 3) << 5);
        }
        if (!atlas.pairs().containsKey(base)) {
            return base.transparency().hasTranslucent() ? bits : bits | 0x10;
        }
        if (sofron$lastOre != pos.asLong()) {
            var level = ((LevelSliceAccessor)(Object)slice).sofron$level();
            pl.sofron.light.emissive.OreFades.observe(level.getLightEngine(),pos);
            sofron$lastOre = pos.asLong();
        }
        return bits | (1 << 3) | ((pos.getX() & 1) << 4)
            | ((pos.getY() & 1) << 5) | ((pos.getZ() & 1) << 6);
    }

    @Redirect(method = "bufferQuad", at = @At(value = "INVOKE", target =
        "Lnet/caffeinemc/mods/sodium/client/render/chunk/compile/buffers/ChunkModelBuilder;addSprite(Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;)V"))
    private void sofron$animatePairedMask(ChunkModelBuilder builder, TextureAtlasSprite base) {
        builder.addSprite(base);
        var mask = sofron$atlas.pairs().get(base);
        if (mask != null) builder.addSprite(mask);
    }
}
