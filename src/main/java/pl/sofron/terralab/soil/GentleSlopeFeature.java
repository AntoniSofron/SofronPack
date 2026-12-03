package pl.sofron.terralab.soil;

import java.util.IdentityHashMap;
import java.util.Collections;
import java.util.Set;
import com.mojang.serialization.MapCodec;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.GenerationStep;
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
        CoveredSoil.register();
        var id = Identifier.parse("sofronpack:gentle_slopes");
        Registry.register(BuiltInRegistries.FEATURE_TYPE, id, CODEC);
        BiomeModifications.addFeature(BiomeSelectors.foundInOverworld(), GenerationStep.Decoration.TOP_LAYER_MODIFICATION,
                ResourceKey.create(Registries.PLACED_FEATURE, id));
    }

    @Override
    public MapCodec<GentleSlopeFeature> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos origin) {
        var chunk = level.getChunk(origin.getX() >> 4, origin.getZ() >> 4);
        if (chunk.getAllReferences().keySet().stream().anyMatch(structure ->
                structure.step() == GenerationStep.Decoration.SURFACE_STRUCTURES)) return false;
        return new TerrainFaces(level, chunk, SURFACES, TRANSITIONS).place();
    }
}
