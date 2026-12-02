package pl.sofron.terralab.trees.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(TreeGrower.class)
abstract class SaplingGrowerMixin {
    @Unique private static final ResourceKey<Biome> SHRUBLAND =
            ResourceKey.create(Registries.BIOME, Identifier.parse("sofronpack:shrubland"));

    @ModifyExpressionValue(method = "growTree", at = {
            @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/grower/TreeGrower;getConfiguredFeature(Lnet/minecraft/util/RandomSource;Z)Lnet/minecraft/resources/ResourceKey;"),
            @At(value = "INVOKE", target = "Lnet/minecraft/world/level/block/grower/TreeGrower;getConfiguredMegaFeature(Lnet/minecraft/util/RandomSource;)Lnet/minecraft/resources/ResourceKey;")
    })
    private ResourceKey<Feature> sofronpack$plantedTree(ResourceKey<Feature> key, ServerLevel level,
            ChunkGenerator generator, BlockPos pos, BlockState state, RandomSource random) {
        if (key == null) return null;
        var id = key.identifier();
        String path = id.getPath();
        if (id.getNamespace().equals("minecraft")) {
            switch (path) {
                case "oak", "fancy_oak", "oak_bees_005", "fancy_oak_bees_005", "jungle_tree_no_vine" -> {
                    var biome = level.getBiome(pos);
                    boolean jungle = path.equals("jungle_tree_no_vine");
                    if ((biome.is(SHRUBLAND) || biome.is(BiomeTags.IS_JUNGLE)) && random.nextInt(5) == 0)
                        return sofronpack$key(jungle ? "minecraft:jungle_bush" : "sofronpack:oak_shrub");
                    if (jungle) return key;
                    if ((biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)) && random.nextInt(4) == 0)
                        return sofronpack$key(random.nextBoolean() ? "minecraft:swamp_oak" : "sofronpack:sapling/swamp_willow");
                }
                case "spruce", "mega_spruce", "mega_pine" -> {
                    // A planted spruce keeps spruce wood even in a fir forest.
                    if (random.nextBoolean()) return sofronpack$key("sofronpack:vanilla_" + path);
                    return sofronpack$key("sofronpack:sapling/" + path);
                }
                case "birch", "birch_bees_005", "cherry", "cherry_bees_005", "pale_oak_bonemeal",
                     "azalea_tree", "mangrove", "tall_mangrove", "red_poplar", "yellow_poplar", "orange_poplar" -> { }
                default -> { return key; }
            }
        } else if (id.getNamespace().equals("sofronpack")) {
            switch (path) {
                case "fir_tree", "mega_fir_tree", "pine_tree", "mega_pine_tree", "chestnut_tree", "fancy_chestnut_tree" -> { }
                default -> { return key; }
            }
        } else return key;
        return random.nextBoolean() ? key : sofronpack$key("sofronpack:sapling/" + path);
    }

    @Unique private static ResourceKey<Feature> sofronpack$key(String id) {
        return ResourceKey.create(Registries.FEATURE, Identifier.parse(id));
    }
}
