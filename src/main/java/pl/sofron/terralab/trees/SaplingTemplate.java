package pl.sofron.terralab.trees;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.TreeFeature;

public record SaplingTemplate(Holder<Feature> original, String model, boolean giant) implements Feature {
    public static final MapCodec<SaplingTemplate> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
            Feature.CODEC.fieldOf("original").forGetter(SaplingTemplate::original),
            Codec.STRING.fieldOf("model").forGetter(SaplingTemplate::model),
            Codec.BOOL.fieldOf("giant").forGetter(SaplingTemplate::giant)
    ).apply(instance, SaplingTemplate::new));

    @Override public MapCodec<SaplingTemplate> codec() { return CODEC; }

    @Override
    public boolean place(WorldGenLevel level, ChunkGenerator generator, RandomSource random, BlockPos pos) {
        if (!(original.value() instanceof TreeFeature tree)) return original.value().place(level, generator, random, pos);
        Rotation rotation = Rotation.getRandom(random);
        if (model.equals("willow")) {
            int v = random.nextInt(GroundedWillow.ROOTS.size());
            return TreeTemplates.place(level, random, pos, tree, "swamp_willow_" + (v + 1),
                    GroundedWillow.ROOTS.get(v), Blocks.OAK_LOG, Blocks.OAK_WOOD, Blocks.OAK_LEAVES, rotation);
        }
        if (model.equals("oak") || model.equals("chestnut")) {
            boolean first = random.nextBoolean();
            return TreeTemplates.place(level, random, pos, tree, first ? "oak_1" : "oak_2",
                    new BlockPos(6, 0, first ? 6 : 7), Blocks.OAK_LOG, Blocks.OAK_WOOD, Blocks.OAK_LEAVES,
                    rotation, model.equals("chestnut") ? TreeWoodContent.CHESTNUT : null);
        }
        boolean pine = model.equals("pine");
        var family = pine ? TreeWoodContent.PINE : model.equals("fir") ? TreeWoodContent.FIR : null;
        int v = 1 + random.nextInt(giant ? 2 : pine ? 3 : 5);
        int root = giant ? (!pine && v == 1 ? 4 : 5) : v >= (pine ? 3 : 4) ? 3 : 2;
        String path = (giant ? "tall_" : "") + (pine ? "pine_" : "spruce_") + v;
        if (giant) pos = TreeTemplates.twoByTwoAnchor(pos, rotation);
        return TreeTemplates.place(level, random, pos, tree, path, new BlockPos(root, 0, root),
                Blocks.SPRUCE_LOG, Blocks.SPRUCE_WOOD, Blocks.SPRUCE_LEAVES, rotation, family);
    }
}
