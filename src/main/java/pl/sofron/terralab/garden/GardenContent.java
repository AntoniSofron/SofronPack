package pl.sofron.terralab.garden;

import java.util.*;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.fabricmc.fabric.api.item.v1.BlockTransformerHelper;
import net.fabricmc.fabric.api.registry.FlammableBlockRegistry;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityType;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.entity.BlockEntityTypes;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.*;
import net.minecraft.resources.*;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.item.*;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.grower.TreeGrower;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.sounds.AmbientLeavesBlockSoundPlayer;
import net.minecraft.world.level.block.state.properties.BlockSetType;

public final class GardenContent {
    private static final List<Block> blocks = new ArrayList<>();
    static Identifier id(String path) { return Identifier.fromNamespaceAndPath("sofronpack",path); }
    private static final List<Item> natural = new ArrayList<>(), functional = new ArrayList<>();
    private static Block block(String name, Block base, Function<BlockBehaviour.Properties,Block> factory) {
        var id = id(name);
        var key = ResourceKey.create(Registries.BLOCK,id);
        return Registry.register(BuiltInRegistries.BLOCK,key,factory.apply(BlockBehaviour.Properties.ofFullCopy(base).setId(key)));
    }
    private static Item.Properties itemProps(String name) {
        return new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id(name))).useBlockDescriptionPrefix();
    }
    private static Block part(String name, Block base, Function<BlockBehaviour.Properties,Block> factory) {
        Block block=block(name,base,factory);
        var id=id(name);
        Registry.register(BuiltInRegistries.ITEM,id,new BlockItem(block,new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id)).useBlockDescriptionPrefix()));
        blocks.add(block);
        return block;
    }
    public static void register() {
        Registry.register(BuiltInRegistries.FEATURE_TYPE,id("garden_tree"),GardenTree.CODEC);
        for (String name : List.of("cypress","palm","redwood")) registerWood(name);
        Block clover = part("clover", Blocks.PINK_PETALS, p -> new FlowerBedBlock(p, 3));
        blocks.remove(clover);
        natural.add(clover.asItem());
        var cloverBiomes = Set.of("minecraft:meadow", "minecraft:plains", "minecraft:sunflower_plains",
                "minecraft:flower_forest", "minecraft:forest", "minecraft:swamp", "sofronpack:rainforest");
        net.fabricmc.fabric.api.biome.v1.BiomeModifications.addFeature(
                context -> cloverBiomes.contains(context.getBiomeKey().identifier().toString()),
                net.minecraft.world.level.levelgen.GenerationStep.Decoration.VEGETAL_DECORATION,
                ResourceKey.create(Registries.PLACED_FEATURE, id("clover")));
        part("lavender",Blocks.ALLIUM,p -> new FlowerBlock(MobEffects.REGENERATION,3,p));
        part("tatami", Blocks.OAK_PLANKS, TatamiBlock::new);
        for (String panel : List.of("washi_panel", "washi_lattice_panel"))
            part(panel, Blocks.GLASS_PANE, p -> new ConnectedPane(p.sound(SoundType.WOOL)));
        part("decorative_window", Blocks.GLASS_PANE, ConnectedPane::new);
        part("lifting_window", Blocks.GLASS_PANE, PanelBlock::new);
        part("sliding_washi_door",Blocks.OAK_DOOR,p -> new SlidingDoor(p));
        var doors = BuiltInRegistries.BLOCK.stream().filter(b -> b instanceof DoorBlock && !(b instanceof SlidingDoor))
                .filter(b -> Set.of("sofronpack","minecraft").contains(BuiltInRegistries.BLOCK.getKey(b).getNamespace())).toList();
        for (var door : doors) part("tall_"+BuiltInRegistries.BLOCK.getKey(door).getPath(),door,p -> new TallDoor(((DoorBlock)door).type(),p));
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.withDefaultNamespace("building_blocks")))
                .register(out -> blocks.forEach(out::accept));
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.withDefaultNamespace("natural_blocks")))
                .register(out -> natural.forEach(out::accept));
        CreativeModeTabEvents.modifyOutputEvent(ResourceKey.create(Registries.CREATIVE_MODE_TAB,Identifier.withDefaultNamespace("functional_blocks")))
                .register(out -> functional.forEach(out::accept));
    }
    private static Block woodPart(String name,Block base,Function<BlockBehaviour.Properties,Block> factory,int burn,int spread,List<Item> extraTab) {
        Block b=part(name,base,factory);
        FlammableBlockRegistry.getDefaultInstance().add(b,burn,spread);
        if(extraTab!=null){blocks.remove(b);extraTab.add(b.asItem());}
        return b;
    }
    private static void registerWood(String n) {
        boolean palm=n.equals("palm");
        BlockSetType set=palm?BlockSetType.JUNGLE:BlockSetType.SPRUCE;
        WoodType type=palm?WoodType.JUNGLE:WoodType.SPRUCE;
        // Keep the five existing IDs and their original tree grower and door class.
        Block log=woodPart(n+"_log",Blocks.OAK_LOG,RotatedPillarBlock::new,5,5,null);
        Block planks=woodPart(n+"_planks",Blocks.OAK_PLANKS,Block::new,5,20,null);
        woodPart(n+"_leaves",Blocks.OAK_LEAVES,p->new LeavesBlock(AmbientLeavesBlockSoundPlayer.noAmbientSound(),p),30,60,natural);
        ResourceKey<net.minecraft.world.level.levelgen.feature.Feature> key=ResourceKey.create(Registries.FEATURE,id(n));
        var grower=new TreeGrower("sofronpack:"+n,WeightedList.of(key),WeightedList.of(),WeightedList.of(),key);
        Block sapling=woodPart(n+"_sapling",Blocks.OAK_SAPLING,p->new SaplingBlock(grower,p),60,100,natural);
        woodPart(n+"_door",Blocks.OAK_DOOR,p->new GardenDoor(BlockSetType.OAK,p),5,20,null);
        Block wood=woodPart(n+"_wood",palm?Blocks.JUNGLE_WOOD:Blocks.SPRUCE_WOOD,RotatedPillarBlock::new,5,5,null);
        Block strippedLog=woodPart("stripped_"+n+"_log",palm?Blocks.STRIPPED_JUNGLE_LOG:Blocks.STRIPPED_SPRUCE_LOG,RotatedPillarBlock::new,5,5,null);
        Block strippedWood=woodPart("stripped_"+n+"_wood",palm?Blocks.STRIPPED_JUNGLE_WOOD:Blocks.STRIPPED_SPRUCE_WOOD,RotatedPillarBlock::new,5,5,null);
        BlockTransformerHelper.registerStripping(log,strippedLog.defaultBlockState());
        BlockTransformerHelper.registerStripping(wood,strippedWood.defaultBlockState());
        block("potted_"+n+"_sapling",Blocks.POTTED_OAK_SAPLING,p->new FlowerPotBlock(sapling,p));
        woodPart(n+"_stairs",Blocks.OAK_STAIRS,p->new StairBlock(planks.defaultBlockState(),p),5,20,null);
        woodPart(n+"_slab",Blocks.OAK_SLAB,SlabBlock::new,5,20,null);
        woodPart(n+"_fence",Blocks.OAK_FENCE,FenceBlock::new,5,20,null);
        woodPart(n+"_fence_gate",Blocks.OAK_FENCE_GATE,p->new FenceGateBlock(type,p),5,20,null);
        woodPart(n+"_trapdoor",Blocks.OAK_TRAPDOOR,p->new TrapDoorBlock(set,p),5,20,null);
        woodPart(n+"_button",Blocks.OAK_BUTTON,p->new ButtonBlock(set,30,p),5,20,functional);
        woodPart(n+"_pressure_plate",Blocks.OAK_PRESSURE_PLATE,p->new PressurePlateBlock(set,p),5,20,functional);
        Block shelf=woodPart(n+"_shelf",Blocks.OAK_SHELF,ShelfBlock::new,5,20,functional);
        ((FabricBlockEntityType)(Object)BlockEntityTypes.SHELF).addValidBlock(shelf);
        Block sign=block(n+"_sign",Blocks.OAK_SIGN,p->new StandingSignBlock(type,p));
        Block wall=block(n+"_wall_sign",Blocks.OAK_WALL_SIGN,p->new WallSignBlock(type,p));
        Block hanging=block(n+"_hanging_sign",Blocks.OAK_HANGING_SIGN,p->new CeilingHangingSignBlock(type,p));
        Block wallHanging=block(n+"_wall_hanging_sign",Blocks.OAK_WALL_HANGING_SIGN,p->new WallHangingSignBlock(type,p));
        functional.add(Registry.register(BuiltInRegistries.ITEM,id(n+"_sign"),
                new StandingAndWallBlockItem(sign,wall,Direction.DOWN,itemProps(n+"_sign").stacksTo(16))));
        functional.add(Registry.register(BuiltInRegistries.ITEM,id(n+"_hanging_sign"),
                new HangingSignItem(hanging,wallHanging,itemProps(n+"_hanging_sign").stacksTo(16))));
        for(Block b:new Block[]{sign,wall})((FabricBlockEntityType)(Object)BlockEntityTypes.SIGN).addValidBlock(b);
        for(Block b:new Block[]{hanging,wallHanging})((FabricBlockEntityType)(Object)BlockEntityTypes.HANGING_SIGN).addValidBlock(b);
        for(Block b:new Block[]{sign,wall,hanging,wallHanging})FlammableBlockRegistry.getDefaultInstance().add(b,5,20);
    }
    private static final class ConnectedPane extends IronBarsBlock {
        ConnectedPane(Properties properties) { super(properties); }
    }

    static class GardenDoor extends DoorBlock {
        GardenDoor(BlockSetType type, BlockBehaviour.Properties p) { super(type,p); }
    }
}
