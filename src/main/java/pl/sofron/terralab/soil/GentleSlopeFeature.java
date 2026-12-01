package pl.sofron.terralab.soil;

import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

public final class GentleSlopeFeature implements Feature {
    private static final MapCodec<GentleSlopeFeature> CODEC = MapCodec.unit(new GentleSlopeFeature());

    public static void register() {
        var id = Identifier.parse("sofronpack:gentle_slopes");
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id, CODEC);
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
                ResourceKey.create(Registries.PLACED_FEATURE, id));
    }

    @Override
    public MapCodec<GentleSlopeFeature> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        if (!level.getChunk(origin).getAllReferences().isEmpty()) return false;
        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;
        boolean placed = false;
        // One candidate per 4x4 patch. Write only in this chunk, including its boundary columns.
        for (int dx = 0; dx < 16; dx += 4) {
            for (int dz = 0; dz < 16; dz += 4) {
                int x = startX + dx + random.nextInt(4);
                int z = startZ + dz + random.nextInt(4);
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z);
                BlockPos pos = new BlockPos(x, y, z);
                if (y > level.getMaxY() || !level.isEmptyBlock(pos)) continue;
                BlockState cover = level.getBlockState(pos.below());
                boolean snowy = cover.is(Blocks.SNOW);
                if (snowy) {
                    if (cover.getValue(SnowLayerBlock.LAYERS) > 3) continue;
                    pos = pos.below();
                }
                Block base = level.getBlockState(pos.below()).getBlock();
                if (!naturalSurface(base)) continue;
                Direction uphill = uphill(level, pos, base);
                if (uphill == null) continue;
                Block material = snowy ? Blocks.SNOW_BLOCK : base;
                boolean stairs = random.nextInt(6) == 0;
                Block shape = material == Blocks.STONE ? (stairs ? Blocks.STONE_STAIRS : Blocks.STONE_SLAB)
                        : (stairs ? SoilBlocks.stairs(material) : SoilBlocks.slab(material));
                BlockState state = shape.defaultBlockState();
                if (stairs) state = state.setValue(StairBlock.FACING, uphill);
                placed |= level.setBlock(pos, state, Block.UPDATE_CLIENTS);
            }
        }
        return placed;
    }

    private static boolean naturalSurface(Block block) {
        return block == Blocks.GRASS_BLOCK || block == Blocks.DIRT || block == Blocks.SAND
                || block == Blocks.RED_SAND || block == Blocks.SNOW_BLOCK || block == Blocks.STONE;
    }

    private static Direction uphill(WorldGenLevel level, BlockPos pos, Block base) {
        Direction ascent = null;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(pos.relative(side)).is(base)) {
                if (ascent != null) return null;
                ascent = side;
            }
        }
        if (ascent == null) return null;
        // Both terraces must extend beyond the immediate step. Reject holes, ridges and cliffs.
        var cursor = new BlockPos.MutableBlockPos();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                cursor.set(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                var middle = level.getBlockState(cursor);
                if (middle.is(base)) {
                    cursor.move(Direction.UP);
                    var top = level.getBlockState(cursor);
                    if (!top.isAir() && !top.is(Blocks.SNOW)) return null;
                } else {
                    if (!middle.isAir() && !middle.is(Blocks.SNOW)) return null;
                    cursor.move(Direction.DOWN);
                    if (!naturalSurface(level.getBlockState(cursor).getBlock())) return null;
                }
            }
        }
        return level.getBlockState(pos.relative(ascent, 2)).is(base) ? ascent : null;
    }
}
