package pl.sofron.terralab.soil;

import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.Set;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.StairBlock;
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
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.GenerationStep;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;

public final class GentleSlopeFeature implements Feature {
    private static final MapCodec<GentleSlopeFeature> CODEC = MapCodec.unit(new GentleSlopeFeature());

    private record Shapes(Block slab, Block stairs) {}
    private static final IdentityHashMap<Block, Shapes> SURFACES = new IdentityHashMap<>();
    private static final Set<Block> TRANSITIONS = Collections.newSetFromMap(new IdentityHashMap<>());

    private static void add(Block base, Block slab, Block stairs) {
        SURFACES.put(base, new Shapes(slab, stairs));
        TRANSITIONS.add(slab);
        TRANSITIONS.add(stairs);
    }

    public static void register() {
        add(Blocks.STONE, Blocks.STONE_SLAB, Blocks.STONE_STAIRS);
        add(Blocks.GRANITE, Blocks.GRANITE_SLAB, Blocks.GRANITE_STAIRS);
        add(Blocks.ANDESITE, Blocks.ANDESITE_SLAB, Blocks.ANDESITE_STAIRS);
        add(Blocks.DIORITE, Blocks.DIORITE_SLAB, Blocks.DIORITE_STAIRS);
        add(Blocks.TUFF, Blocks.TUFF_SLAB, Blocks.TUFF_STAIRS);
        add(Blocks.SANDSTONE, Blocks.SANDSTONE_SLAB, Blocks.SANDSTONE_STAIRS);
        add(Blocks.RED_SANDSTONE, Blocks.RED_SANDSTONE_SLAB, Blocks.RED_SANDSTONE_STAIRS);
        add(Blocks.COBBLESTONE, Blocks.COBBLESTONE_SLAB, Blocks.COBBLESTONE_STAIRS);
        add(Blocks.MOSSY_COBBLESTONE, Blocks.MOSSY_COBBLESTONE_SLAB, Blocks.MOSSY_COBBLESTONE_STAIRS);
        for (Block base : new Block[]{
                Blocks.GRAVEL, Blocks.DIRT, Blocks.GRASS_BLOCK, Blocks.SAND,
                Blocks.RED_SAND, Blocks.SNOW_BLOCK, Blocks.PODZOL, Blocks.COARSE_DIRT,
                Blocks.ROOTED_DIRT, Blocks.MUD, Blocks.CLAY, Blocks.MYCELIUM,
                Blocks.CALCITE, Blocks.SMOOTH_BASALT, Blocks.DRIPSTONE_BLOCK, Blocks.DEEPSLATE}) {
            add(base, SoilBlocks.slab(base), SoilBlocks.stairs(base));
        }
        var id = Identifier.parse("sofronpack:gentle_slopes");
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id, CODEC);
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
                ResourceKey.create(Registries.PLACED_FEATURE, id));
    }

    @Override
    public MapCodec<GentleSlopeFeature> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        int startX = origin.getX() & ~15;
        int startZ = origin.getZ() & ~15;
        int[] heights = new int[TerraceGrid.SIZE * TerraceGrid.SIZE];
        Block[] surfaces = new Block[heights.length];
        var cursor = new BlockPos.MutableBlockPos();
        // Include neighboring columns for both the two-deep terraces and their continuation.
        for (int z = -3; z < 19; z++) {
            for (int x = -3; x < 19; x++) {
                int index = TerraceGrid.index(x, z);
                int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, startX + x, startZ + z) - 1;
                cursor.set(startX + x, y, startZ + z);
                var state = level.getBlockState(cursor);
                boolean snow = state.is(Blocks.SNOW);
                boolean thinSnow = snow && state.getValue(SnowLayerBlock.LAYERS) <= 3;
                boolean existing = TRANSITIONS.contains(state.getBlock()) && (state.getBlock() instanceof SlabBlock
                        ? state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM
                        : state.getValue(StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM);
                boolean plant = state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN);
                if (snow || existing || plant) {
                    y--;
                    cursor.set(startX + x, y, startZ + z);
                    state = level.getBlockState(cursor);
                }
                if (!SURFACES.containsKey(state.getBlock())) {
                    heights[index] = TerraceGrid.BLOCKED;
                    continue;
                }
                heights[index] = y;
                if ((!snow || thinSnow) && !plant && y < level.getMaxY()) {
                    surfaces[index] = thinSnow ? Blocks.SNOW_BLOCK : state.getBlock();
                }
            }
        }

        // Surface structures retain their authored roads and foundations. Underground
        // mineshafts and other buried structures do not exclude the landscape above.
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                var chunk = level.getChunk((startX >> 4) + dx, (startZ >> 4) + dz, ChunkStatus.STRUCTURE_REFERENCES, false);
                if (chunk == null || chunk.getAllReferences().keySet().stream().noneMatch(structure ->
                        structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES)) continue;
                for (int z = Math.max(-1, dz * 16); z <= Math.min(16, dz * 16 + 15); z++)
                    for (int x = Math.max(-1, dx * 16); x <= Math.min(16, dx * 16 + 15); x++)
                        surfaces[TerraceGrid.index(x, z)] = null;
            }
        }

        boolean[] edge = new boolean[heights.length];
        for (int z = -1; z <= 16; z++) {
            for (int x = -1; x <= 16; x++) {
                int i = TerraceGrid.index(x, z);
                edge[i] = surfaces[i] != null && TerraceGrid.isStep(heights, i);
            }
        }

        boolean placed = false;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = TerraceGrid.index(x, z);
                if (!TerraceGrid.inBand(heights, edge, i)) continue;
                cursor.set(startX + x, heights[i] + 1, startZ + z);
                var target = level.getBlockState(cursor);
                if (!target.isAir() && !target.is(Blocks.SNOW)) continue;
                Shapes shapes = SURFACES.get(surfaces[i]);
                if ((heights[i] & 1) == 0) {
                    int uphill = TerraceGrid.uphillOffset(heights, i);
                    Direction facing = uphill == 1 ? Direction.EAST : uphill == -1 ? Direction.WEST
                            : uphill == TerraceGrid.SIZE ? Direction.SOUTH : Direction.NORTH;
                    var stairs = shapes.stairs().defaultBlockState().setValue(StairBlock.FACING, facing);
                    placed |= level.setBlock(cursor, stairs, Block.UPDATE_CLIENTS);
                    continue;
                }
                placed |= level.setBlock(cursor, shapes.slab().defaultBlockState(), Block.UPDATE_CLIENTS);
            }
        }
        return placed;
    }
}
