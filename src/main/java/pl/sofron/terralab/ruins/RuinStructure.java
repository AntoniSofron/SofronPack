package pl.sofron.terralab.ruins;

import com.mojang.serialization.MapCodec;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SpawnerBlockEntity;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructurePiece;
import net.minecraft.world.level.levelgen.structure.StructureType;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceType;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

public final class RuinStructure extends Structure {
    private static final Identifier TEMPLATE = Identifier.parse("sofronpack:ruine_1");
    private static final MapCodec<RuinStructure> CODEC = simpleCodec(RuinStructure::new);
    private static final StructureType<RuinStructure> TYPE = () -> CODEC;
    private static final StructurePieceType PIECE = RuinPiece::new;

    public static void register() {
        Registry.register(BuiltInRegistries.STRUCTURE_TYPE, Identifier.parse("sofronpack:ruin"), TYPE);
        Registry.register(BuiltInRegistries.STRUCTURE_PIECE, TEMPLATE, PIECE);
    }

    private RuinStructure(StructureSettings settings) { super(settings); }
    @Override public StructureType<?> type() { return TYPE; }

    private static int height(GenerationContext c, int x, int z) {
        return c.chunkGenerator().getFirstOccupiedHeight(x, z, Heightmap.Types.OCEAN_FLOOR_WG,
                c.heightAccessor(), c.randomState());
    }

    @Override protected Optional<GenerationStub> findGenerationPoint(GenerationContext c) {
        int x = c.chunkPos().getMiddleBlockX(), z = c.chunkPos().getMiddleBlockZ();
        int y = height(c, x, z);
        int sea = c.chunkGenerator().getSeaLevel();
        if (y < sea || y + 23 > c.heightAccessor().getMaxY()) return Optional.empty();
        for (int dx = -8; dx <= 8; dx += 8) for (int dz = -8; dz <= 8; dz += 8) {
            if (dx == 0 && dz == 0) continue;
            int edge = height(c, x + dx, z + dz);
            if (edge < sea || Math.abs(edge - y) > 4) return Optional.empty();
        }
        BlockPos center = new BlockPos(x, y + 1, z);
        return Optional.of(new GenerationStub(center, pieces -> pieces.addPiece(new RuinPiece(center))));
    }

    private static final class RuinPiece extends StructurePiece {
        private static final List<EntityType<?>> MOBS = List.of(EntityTypes.SKELETON, EntityTypes.ZOMBIE,
                EntityTypes.CREEPER, EntityTypes.SPIDER);

        RuinPiece(BlockPos center) {
            super(PIECE, 0, BoundingBox.fromCorners(center.offset(-10, -6, -9), center.offset(9, 22, 9)));
        }

        RuinPiece(StructurePieceSerializationContext context, CompoundTag tag) { super(PIECE, tag); }
        @Override protected void addAdditionalSaveData(StructurePieceSerializationContext context, CompoundTag tag) {}

        @Override public void postProcess(WorldGenLevel world, StructureManager structures, ChunkGenerator generator,
                RandomSource random, BoundingBox clip, ChunkPos chunk, BlockPos pivot) {
            var template = world.getLevel().getServer().getStructureTemplateManager().get(TEMPLATE).orElseThrow();
            var origin = new BlockPos(boundingBox.minX(), boundingBox.minY() + 6, boundingBox.minZ());
            var settings = new StructurePlaceSettings().setBoundingBox(clip).setRandom(random).setKnownShape(true);
            if (!template.placeInWorld(world, origin, origin, settings, random, 2)) return;
            for (int x = 0; x < 20; x++) for (int z = 0; z < 19; z++) {
                BlockPos base = origin.offset(x, 0, z);
                if (!clip.isInside(base) || world.isEmptyBlock(base)) continue;
                for (int depth = 1; depth <= 6; depth++) {
                    var below = base.below(depth);
                    if (world.getBlockState(below).isSolidRender()) break;
                    world.setBlock(below, Blocks.COBBLESTONE.defaultBlockState(), 2);
                }
            }

            // The complete roof garden and dungeon belong to the start chunk.
            // Never reroll their contents while placing the eight neighbouring slices.
            BlockPos spawner = origin.offset(10, 3, 9);
            if (!clip.isInside(spawner)) return;
            if (world.getBlockEntity(spawner) instanceof SpawnerBlockEntity cage) {
                cage.setEntityId(MOBS.get(random.nextInt(MOBS.size())), random);
            }
            for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                if (world.getBlockEntity(spawner.relative(dir)) instanceof ChestBlockEntity chest) {
                    chest.setLootTable(BuiltInLootTables.SIMPLE_DUNGEON, random.nextLong());
                }
            }
            String biome = world.getBiome(spawner.below(3)).unwrapKey().orElseThrow().identifier().getPath();
            garden(world, generator, random, spawner.above(18), biome);
        }
    }

    private static void garden(WorldGenLevel world, ChunkGenerator generator, RandomSource random,
                               BlockPos roof, String biome) {
        Block soil = switch (biome) {
            case "desert" -> Blocks.SAND;
            case "badlands", "eroded_badlands", "wooded_badlands" -> Blocks.RED_SAND;
            default -> Blocks.GRASS_BLOCK;
        };
        if (soil != Blocks.GRASS_BLOCK) {
            for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++)
                world.setBlock(roof.offset(x, 0, z), soil.defaultBlockState(), 2);
        }
        // Run before biome vegetation so normal flower patches, snow and additional trees can follow.
        String tree = switch (biome) {
            case "taiga", "snowy_taiga", "grove", "old_growth_spruce_taiga" ->
                    random.nextBoolean() ? "minecraft:spruce" : "sofronpack:fir_tree";
            case "old_growth_fir_taiga" -> "sofronpack:fir_tree";
            case "old_growth_pine_taiga" -> "sofronpack:pine_tree";
            case "forest", "flower_forest", "dappled_forest" -> random.nextBoolean() ? "minecraft:oak" : "minecraft:birch";
            case "birch_forest", "old_growth_birch_forest" -> "minecraft:birch";
            case "dark_forest" -> "minecraft:dark_oak";
            case "pale_garden" -> "minecraft:pale_oak";
            case "cherry_grove" -> "minecraft:cherry";
            case "rainforest", "windswept_forest" -> "minecraft:oak";
            case "jungle", "sparse_jungle", "bamboo_jungle" -> "minecraft:jungle_tree";
            case "tropical_island" -> "sofronpack:tropical_island_trees";
            case "redwood_forest" -> "sofronpack:redwood";
            case "cypress_hills" -> "sofronpack:cypress";
            case "shrubland" -> "sofronpack:oak_shrub";
            case "savanna", "savanna_plateau", "windswept_savanna" -> "minecraft:acacia";
            case "swamp" -> "minecraft:swamp_oak";
            case "mangrove_swamp" -> "minecraft:mangrove";
            default -> null;
        };
        if (tree != null && roof.getY() + 44 < world.getMaxY()) {
            var key = ResourceKey.create(Registries.FEATURE, Identifier.parse(tree));
            world.registryAccess().lookupOrThrow(Registries.FEATURE).getOrThrow(key).value()
                    .place(world, generator, random, roof.above());
        }
        for (int x = -6; x <= 6; x++) for (int z = -6; z <= 6; z++) {
            if (random.nextInt(soil == Blocks.GRASS_BLOCK ? 4 : 15) != 0) continue;
            var pos = roof.offset(x, 1, z);
            if (!world.isEmptyBlock(pos)) continue;
            Block plant = switch (biome) {
                case "desert", "badlands", "eroded_badlands", "wooded_badlands" -> Blocks.DEAD_BUSH;
                case "lavender_fields" -> BuiltInRegistries.BLOCK.getValue(Identifier.parse("sofronpack:lavender"));
                case "mushroom_fields" -> random.nextBoolean() ? Blocks.RED_MUSHROOM : Blocks.BROWN_MUSHROOM;
                case "taiga", "snowy_taiga", "old_growth_fir_taiga", "old_growth_pine_taiga",
                     "old_growth_spruce_taiga", "redwood_forest", "jungle", "rainforest" -> Blocks.FERN;
                case "meadow", "flower_forest" -> random.nextBoolean() ? Blocks.CORNFLOWER : Blocks.OXEYE_DAISY;
                case "swamp" -> Blocks.BLUE_ORCHID;
                default -> Blocks.SHORT_GRASS;
            };
            var state = plant.defaultBlockState();
            if (state.canSurvive(world, pos)) world.setBlock(pos, state, 2);
        }
    }
}
