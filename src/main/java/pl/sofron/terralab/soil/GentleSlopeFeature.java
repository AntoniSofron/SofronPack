package pl.sofron.terralab.soil;

import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.Set;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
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

    private static final IdentityHashMap<Block, Block> SURFACES = new IdentityHashMap<>();
    private static final Set<Block> TRANSITIONS = Collections.newSetFromMap(new IdentityHashMap<>());

    private static void add(Block base, Block slab, Block stairs) {
        SURFACES.put(base, slab);
        TRANSITIONS.add(slab);
        // Recognize terraces generated before 0.1.131 at old chunk boundaries.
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
        java.util.Arrays.fill(heights, Integer.MAX_VALUE);
        // Only probe the outer halo when a terrace actually needs a depth measurement.
        java.util.function.IntUnaryOperator height = index -> {
            if (heights[index] == Integer.MAX_VALUE)
                sampleColumn(level, cursor, startX + index % TerraceGrid.SIZE - 16,
                        startZ + index / TerraceGrid.SIZE - 16, index, heights, surfaces);
            return heights[index];
        };
        for (int z = -6; z < 22; z++)
            for (int x = -6; x < 22; x++)
                height.applyAsInt(TerraceGrid.index(x, z));

        // Surface structures retain their authored roads and foundations. Underground
        // mineshafts and other buried structures do not exclude the landscape above.
        for (int dz = -1; dz <= 1; dz++) {
            for (int dx = -1; dx <= 1; dx++) {
                var chunk = level.getChunk((startX >> 4) + dx, (startZ >> 4) + dz, ChunkStatus.STRUCTURE_REFERENCES, false);
                if (chunk == null || chunk.getAllReferences().keySet().stream().noneMatch(structure ->
                        structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES)) continue;
                for (int z = Math.max(-6, dz * 16); z <= Math.min(21, dz * 16 + 15); z++)
                    for (int x = Math.max(-6, dx * 16); x <= Math.min(21, dx * 16 + 15); x++)
                        surfaces[TerraceGrid.index(x, z)] = null;
            }
        }

        boolean[] edge = new boolean[heights.length];
        for (int z = -4; z <= 19; z++) {
            for (int x = -4; x <= 19; x++) {
                int i = TerraceGrid.index(x, z);
                edge[i] = surfaces[i] != null && TerraceGrid.isStep(heights, i);
            }
        }

        boolean[] band = new boolean[heights.length];
        for (int z = -3; z <= 18; z++) {
            for (int x = -3; x <= 18; x++) {
                int i = TerraceGrid.index(x, z);
                if (!TerraceGrid.inBand(heights, edge, i)) continue;
                for (int up : TerraceGrid.OFFSETS) {
                    int low = heights[i];
                    if (heights[i + up] != low + 1 || heights[i + 2 * up] != low + 1
                            || heights[i - up] != low) continue;
                    band[i] = true;
                    for (int depth = 2; depth < 16; depth++) {
                        int probe = i - depth * up;
                        if (probe < 0 || probe >= heights.length
                                || (Math.abs(up) == 1 && probe / TerraceGrid.SIZE != i / TerraceGrid.SIZE)
                                || height.applyAsInt(probe) != low) break;
                        if (depth == 3) band[i - up] = true;
                        if (depth == 7) band[i - 2 * up] = true;
                        if (depth == 15) band[i - 3 * up] = true;
                    }
                }
            }
        }

        boolean placed = false;
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = TerraceGrid.index(x, z);
                if (!band[i] || surfaces[i] == null) continue;
                cursor.set(startX + x, heights[i] + 1, startZ + z);
                var target = level.getBlockState(cursor);
                if (!target.isAir() && !(target.is(Blocks.SNOW) && target.getValue(SnowLayerBlock.LAYERS) <= 3)) continue;
                var transition = surfaces[i] == Blocks.SNOW_BLOCK
                        ? Blocks.SNOW.defaultBlockState().setValue(SnowLayerBlock.LAYERS, 5)
                        : SURFACES.get(surfaces[i]).defaultBlockState();
                if (level.setBlock(cursor, transition, Block.UPDATE_CLIENTS)) {
                    placed = true;
                    cursor.move(0, -1, 0);
                    var soil = level.getBlockState(cursor);
                    if (soil.is(Blocks.GRASS_BLOCK) || soil.is(Blocks.MYCELIUM) || soil.is(Blocks.PODZOL))
                        level.setBlock(cursor, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                }
            }
        }
        return placed;
    }

    private static void sampleColumn(WorldGenLevel level, BlockPos.MutableBlockPos cursor,
                                     int worldX, int worldZ, int index, int[] heights, Block[] surfaces) {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, worldX, worldZ) - 1;
        cursor.set(worldX, y, worldZ);
        var state = level.getBlockState(cursor);
        boolean snow = state.is(Blocks.SNOW);
        boolean fiveLayers = snow && state.getValue(SnowLayerBlock.LAYERS) == 5;
        boolean thinSnow = snow && state.getValue(SnowLayerBlock.LAYERS) <= 3;
        boolean existing = TRANSITIONS.contains(state.getBlock()) && (state.getBlock() instanceof SlabBlock
                ? state.getValue(SlabBlock.TYPE) == SlabType.BOTTOM
                : state.getValue(StairBlock.HALF) == net.minecraft.world.level.block.state.properties.Half.BOTTOM);
        boolean plant = state.is(Blocks.SHORT_GRASS) || state.is(Blocks.FERN);
        if (snow || existing || plant) {
            y--;
            cursor.set(worldX, y, worldZ);
            state = level.getBlockState(cursor);
        }
        if (!SURFACES.containsKey(state.getBlock())) {
            heights[index] = TerraceGrid.BLOCKED;
            return;
        }
        heights[index] = y;
        if ((!snow || thinSnow || fiveLayers) && !plant && y < level.getMaxY()) {
            surfaces[index] = thinSnow ? Blocks.SNOW_BLOCK : state.getBlock();
        }
    }
}
