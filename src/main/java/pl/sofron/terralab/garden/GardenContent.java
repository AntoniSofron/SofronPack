package pl.sofron.terralab.garden;

import java.util.*;
import java.util.function.Function;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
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
    private static Block part(String name, Block base, Function<BlockBehaviour.Properties,Block> factory) {
        var id = id(name);
        var key = ResourceKey.create(Registries.BLOCK,id);
        Block block = Registry.register(BuiltInRegistries.BLOCK,key,factory.apply(BlockBehaviour.Properties.ofFullCopy(base).setId(key)));
        Registry.register(BuiltInRegistries.ITEM,id,new BlockItem(block,new Item.Properties().setId(ResourceKey.create(Registries.ITEM,id)).useBlockDescriptionPrefix()));
        blocks.add(block);
        return block;
    }
    public static void register() {
        Registry.register(BuiltInRegistries.FEATURE_TYPE,id("garden_tree"),GardenTree.CODEC);
        for (String name : List.of("cypress","palm")) {
            part(name+"_log", Blocks.OAK_LOG, RotatedPillarBlock::new);
            part(name+"_planks", Blocks.OAK_PLANKS, Block::new);
            part(name+"_leaves", Blocks.OAK_LEAVES,p -> new LeavesBlock(AmbientLeavesBlockSoundPlayer.noAmbientSound(),p));
            ResourceKey<net.minecraft.world.level.levelgen.feature.Feature> key = ResourceKey.create(Registries.FEATURE,id(name));
            var grower = new TreeGrower("sofronpack:"+name, WeightedList.of(key), WeightedList.of(),WeightedList.of(),key);
            part(name+"_sapling", Blocks.OAK_SAPLING,p -> new SaplingBlock(grower,p));
            part(name+"_door",Blocks.OAK_DOOR,p -> new GardenDoor(BlockSetType.OAK,p));
        }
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
    }
    private static final class ConnectedPane extends IronBarsBlock {
        ConnectedPane(Properties properties) { super(properties); }
    }

    static class GardenDoor extends DoorBlock {
        GardenDoor(BlockSetType type, BlockBehaviour.Properties p) { super(type,p); }
    }
}
