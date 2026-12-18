package pl.sofron.cycles.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.*;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.animal.chicken.Chicken;
import net.minecraft.world.entity.npc.CatSpawner;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.biome.MobSpawnSettings;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import pl.sofron.cycles.Cycles;
import static pl.sofron.cycles.CalendarRules.Animal.*;

@Mixin(NaturalSpawner.class)
abstract class AnimalSpawns {
    // Increase attempts inside a selected group so biome checks, placement rules and caps still apply.
    @WrapOperation(method="spawnMobsForChunkGeneration",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;count()Lnet/minecraft/util/valueproviders/IntProvider;"))
    private static IntProvider cycleGeneration(MobSpawnSettings.SpawnerData group,Operation<IntProvider> op,
            ServerLevelAccessor world,BlockPos pos,ChunkPos chunk,RandomSource rng) {
        return cycleSize(group,op.call(group),rng);
    }

    @WrapOperation(method="spawnCategoryForPosition(Lnet/minecraft/world/entity/MobCategory;Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/level/chunk/ChunkAccess;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/NaturalSpawner$SpawnPredicate;Lnet/minecraft/world/level/NaturalSpawner$AfterSpawnCallback;)V",
            at=@At(value="INVOKE",target="Lnet/minecraft/world/level/biome/MobSpawnSettings$SpawnerData;count()Lnet/minecraft/util/valueproviders/IntProvider;"))
    private static IntProvider cycleGroup(MobSpawnSettings.SpawnerData group,Operation<IntProvider> op,
            MobCategory type,ServerLevel world) {
        return cycleSize(group,op.call(group),world.getRandom());
    }

    @Unique
    private static IntProvider cycleSize(MobSpawnSettings.SpawnerData group,IntProvider provider,RandomSource rng) {
        var t=group.type();
        var sign=t==EntityTypes.COW ? OX : t==EntityTypes.OCELOT || t==EntityTypes.CAT ? TIGER
                : t==EntityTypes.RABBIT ? RABBIT : t==EntityTypes.HORSE ? HORSE
                : t==EntityTypes.GOAT ? GOAT : t==EntityTypes.CHICKEN ? ROOSTER
                : t==EntityTypes.WOLF ? DOG : t==EntityTypes.PIG ? PIG : null;
        if (sign==null || Cycles.bonus(sign)<=0) return provider;
        int n=provider.sample(rng);
        return ConstantInt.of(n+Cycles.roll(rng,n*Cycles.bonus(sign)));
    }
}

@Mixin(CatSpawner.class)
abstract class TigerCats {
    @Shadow private int nextTick;
    @Inject(method="tick",at=@At("HEAD"))
    private void cycleCat(net.minecraft.server.level.ServerLevel level,boolean enemies,
            org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci) {
        if (nextTick>0) nextTick-=Cycles.roll(level.getRandom(),Cycles.bonus(TIGER));
    }
}

@Mixin(Chicken.class)
abstract class RoosterEggs {
    @ModifyExpressionValue(method="aiStep",at=@At(value="FIELD",
            target="Lnet/minecraft/world/entity/animal/chicken/Chicken;eggTime:I",opcode=180))
    private int cycleEggs(int time) {
        return time-Cycles.roll(((Chicken)(Object)this).getRandom(),Cycles.bonus(ROOSTER));
    }
}
