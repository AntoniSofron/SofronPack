package pl.sofron.terralab.garden;

import com.mojang.serialization.*;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.feature.*;

public record GardenTree(boolean palm) implements Feature {
    public static final MapCodec<GardenTree> CODEC=Codec.BOOL.fieldOf("palm").xmap(GardenTree::new,GardenTree::palm);
    public MapCodec<GardenTree> codec(){return CODEC;}
    public boolean place(WorldGenLevel level,ChunkGenerator generator,RandomSource random,BlockPos pos){
        String species=palm?"palm":"cypress";
        var soil=level.getBlockState(pos.below());
        if(!soil.is(net.minecraft.tags.BlockTags.SUPPORTS_VEGETATION) && !(palm && soil.is(net.minecraft.world.level.block.Blocks.SAND))) return false;
        int height=7+random.nextInt(5), bend=palm?(random.nextBoolean()?1:-1):0;
        var logs=new LinkedHashSet<BlockPos>();var leaves=new LinkedHashSet<BlockPos>();
        for(int y=0;y<height;y++) {
            logs.add(pos.offset(y>=height/2?bend:0,y,0));
            if(y==height/2) logs.add(pos.above(y));
        }
        var crown=pos.offset(bend,height-1,0);
        if(palm){
            leaves.add(crown.above());
            for(int dx=-1;dx<=1;dx++) for(int dz=-1;dz<=1;dz++){
                if(dx==0 && dz==0) continue;
                int length=dx*dz==0?4:3;
                for(int r=1;r<=length;r++){
                    int y=r==length?-1:r<=2?1:0;
                    var leaf=crown.offset(dx*r,y,dz*r);leaves.add(leaf);
                    leaves.add(crown.offset(dx*r,0,dz*r));
                    if(dx*dz!=0) leaves.add(crown.offset(dx*(r-1),0,dz*r));
                }
            }
        } else {
            for(int y=2;y<=height;y++){
                int radius=y==height?0:y>=height-2?1:2;
                for(int x=-radius;x<=radius;x++)for(int z=-radius;z<=radius;z++)
                    if(x*x+z*z<=radius*radius+1) leaves.add(pos.offset(x,y,z));
            }
        }
        leaves.removeAll(logs);
        for(var group:List.of(logs,leaves))for(var p:group)
            if(p.getY()>level.getMaxY() || !TreeFeature.validTreePos(level,p))return false;
        var log=BuiltInRegistries.BLOCK.getValue(GardenContent.id(species+"_log")).defaultBlockState();
        var leaf=BuiltInRegistries.BLOCK.getValue(GardenContent.id(species+"_leaves")).defaultBlockState();
        for(var p:logs)level.setBlock(p,log,19);
        for(var p:leaves) {
            int distance=7;
            for(var trunk:logs)distance=Math.min(distance,p.distManhattan(trunk));
            level.setBlock(p,leaf.setValue(BlockStateProperties.DISTANCE,Math.min(7,distance)),19);
        }
        return true;
    }
}
