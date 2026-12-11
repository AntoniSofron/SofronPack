package pl.sofron.terralab.trees;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class SnowPlantTint extends SnowPlantSearch {
    private static final ThreadLocal<SnowPlantTint> LOCAL = ThreadLocal.withInitial(SnowPlantTint::new);
    private final BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
    private BlockGetter level;
    private int x, y, z;

    private SnowPlantTint() {}

    public static boolean foliage(BlockState state) {
        if (!plant(state)) return false;
        var block = state.getBlock();
        return !(block instanceof FlowerBlock || block instanceof TallFlowerBlock
                || block instanceof FlowerBedBlock || block instanceof SaplingBlock
                || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS)
                || state.is(Blocks.CACTUS_FLOWER) || state.is(Blocks.BAMBOO_SAPLING));
    }

    public static boolean upper(BlockState state) {
        return state.getValueOrElse(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER;
    }

    public static boolean plant(BlockState state) {
        var block = state.getBlock();
        return (block instanceof VegetationBlock || state.is(Blocks.SUGAR_CANE)
                || state.is(Blocks.BAMBOO) || state.is(Blocks.CACTUS) || state.is(Blocks.CACTUS_FLOWER))
                && state.getFluidState().isEmpty();
    }

    /** Select only the baked snowy model. The real soil and plant states stay untouched. */
    public static BlockStateModel groundModel(BlockStateModel original, BlockGetter level, BlockPos pos, BlockState soil) {
        if (!soil.hasProperty(SnowyBlock.SNOWY) || soil.getValue(SnowyBlock.SNOWY)) return original;
        BlockPos above = pos.above();
        BlockState plant = level.getBlockState(above);
        if (!plant(plant) || upper(plant)) return original;
        var cursor = new BlockPos.MutableBlockPos();
        for (var side : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(cursor.setWithOffset(above, side)).is(Blocks.SNOW)) {
                var snowy = soil.setValue(SnowyBlock.SNOWY, true);
                return Minecraft.getInstance().getModelManager().getBlockStateModelSet().get(snowy);
            }
        }
        return original;
    }

    public static Cover cover(BlockGetter level, BlockPos pos, BlockState state) {
        SnowPlantTint worker = LOCAL.get();
        worker.level = level;
        worker.x = pos.getX();
        worker.y = pos.getY() - (upper(state) ? 1 : 0);
        worker.z = pos.getZ();
        try {
            Cover result = worker.search(foliage(state));
            return upper(state) ? withoutLayers(result) : result;
        } finally {
            worker.level = null;
        }
    }

    @Override protected int sample(int dx, int dz) {
        BlockState state = level.getBlockState(cursor.set(x + dx, y, z + dz));
        if (state.is(Blocks.SNOW)) return state.getValue(SnowLayerBlock.LAYERS);
        return foliage(state) && !upper(state) ? FOLIAGE : 0;
    }

    public static BlockState snow(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
    }
}
