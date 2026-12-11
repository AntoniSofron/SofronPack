package pl.sofron.terralab.trees;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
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

    public static boolean grass(BlockState state) {
        return state.is(Blocks.SHORT_GRASS) || state.is(Blocks.TALL_GRASS)
                || state.is(Blocks.SHORT_DRY_GRASS) || state.is(Blocks.TALL_DRY_GRASS);
    }

    public static boolean upper(BlockState state) {
        return state.getValueOrElse(DoublePlantBlock.HALF, DoubleBlockHalf.LOWER) == DoubleBlockHalf.UPPER;
    }

    public static boolean plant(BlockState state) {
        var block = state.getBlock();
        return block instanceof VegetationBlock && (grass(state) || block instanceof FlowerBlock
                || block instanceof FlowerBedBlock || block instanceof SaplingBlock
                || state.is(BlockTags.FLOWERS) || state.is(BlockTags.SAPLINGS));
    }

    public static Cover cover(BlockGetter level, BlockPos pos, BlockState state) {
        SnowPlantTint worker = LOCAL.get();
        worker.level = level;
        worker.x = pos.getX();
        worker.y = pos.getY() - (upper(state) ? 1 : 0);
        worker.z = pos.getZ();
        try {
            return worker.search(grass(state));
        } finally {
            worker.level = null;
        }
    }

    @Override protected int sample(int dx, int dz) {
        BlockState state = level.getBlockState(cursor.set(x + dx, y, z + dz));
        if (state.is(Blocks.SNOW)) return state.getValue(SnowLayerBlock.LAYERS);
        return grass(state) && !upper(state) ? GRASS : 0;
    }

    public static BlockState snow(int layers) {
        return Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, layers);
    }
}
