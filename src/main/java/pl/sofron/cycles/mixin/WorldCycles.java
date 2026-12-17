package pl.sofron.cycles.mixin;

import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.*;
import pl.sofron.cycles.Cycles;
import static pl.sofron.cycles.CalendarRules.Effect.*;
import static pl.sofron.cycles.Cycles.value;
import java.util.List;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.LavaFluid;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ServerLevel.class)
abstract class GrowthCycles {
    @WrapOperation(method="tickChunk",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/block/state/BlockState;randomTick(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;Lnet/minecraft/util/RandomSource;)V"))
    private void cycleGrowth(BlockState state,ServerLevel level,BlockPos pos,RandomSource random,Operation<Void> tick) {
        tick.call(state,level,pos,random);
        Block b=state.getBlock();
        Block soil=b instanceof pl.sofron.terralab.soil.SoilShape shape ? shape.soilBase() : b;
        double bonus;
        if (soil==Blocks.GRASS_BLOCK) bonus=value(GRASS);
        else if (soil==Blocks.MYCELIUM) bonus=value(MYCELIUM);
        else if (b instanceof SaplingBlock) bonus=value(TREES);
        else if (b instanceof VegetationBlock || b instanceof GrowingPlantHeadBlock || b instanceof CactusBlock
                || b instanceof SugarCaneBlock || b instanceof CocoaBlock || b instanceof BambooStalkBlock
                || b instanceof ChorusFlowerBlock || b instanceof StemBlock || b instanceof CropBlock) bonus=value(PLANTS);
        else return;
        for (int i=Cycles.roll(random,bonus);i>0;i--) {
            BlockState current=level.getBlockState(pos);
            if (!current.is(b) || !current.isRandomlyTicking()) break;
            tick.call(current,level,pos,random);
        }
    }
}

@Mixin(NaturalSpawner.SpawnState.class)
interface SpawnLimits {
    @Invoker("canSpawnForCategoryGlobal") boolean cycleGlobal(MobCategory type);
    @Invoker("canSpawnForCategoryLocal") boolean cycleLocal(MobCategory type,ChunkPos pos);
}

@Mixin(NaturalSpawner.class)
abstract class SpawnCycles {
    @WrapOperation(method="spawnForChunk",at=@At(value="INVOKE",
        target="Lnet/minecraft/world/level/NaturalSpawner;spawnCategoryForChunk(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/LevelChunk;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V"))
    private static void cycleSpawns(MobCategory type,ServerLevel level,LevelChunk chunk,
            NaturalSpawner.SpawnPredicate test,NaturalSpawner.AfterSpawnCallback callback,Operation<Void> spawn,
            ServerLevel world,LevelChunk target,NaturalSpawner.SpawnState state,List<MobCategory> categories) {
        spawn.call(type,level,chunk,test,callback);
        double bonus=type.isFriendly() ? value(WOOD_SPAWN)+value(YANG_SPAWN) : value(YIN_SPAWN);
        SpawnLimits limits=(SpawnLimits)(Object)state;
        for (int i=Cycles.roll(level.getRandom(),bonus);i>0;i--) {
            if (!limits.cycleGlobal(type) || !limits.cycleLocal(type,chunk.getPos())) break;
            spawn.call(type,level,chunk,test,callback);
        }
    }
}

@Mixin(LavaFluid.class)
abstract class LavaCycles {
    @ModifyReturnValue(method="getTickDelay",at=@At("RETURN"))
    private int cycleLava(int delay,LevelReader level) {
        return level instanceof ServerLevel s ? Cycles.delay(delay,LAVA,s.getRandom()) : delay;
    }
}

@Mixin(FireBlock.class)
abstract class FireCycles {
    @ModifyReturnValue(method="getFireTickDelay",at=@At("RETURN"))
    private static int cycleFire(int delay,RandomSource random) {
        return Cycles.delay(delay,SPREAD,random);
    }
}
