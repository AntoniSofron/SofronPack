package pl.sofron.cycles.mixin;

import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.MobCategory;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(NaturalSpawner.SpawnState.class)
public interface SpawnLimits {
    @Invoker("canSpawnForCategoryGlobal") boolean cycleGlobal(MobCategory type);
    @Invoker("canSpawnForCategoryLocal") boolean cycleLocal(MobCategory type,ChunkPos pos);
}
