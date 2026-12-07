package pl.sofron.extended.mixin;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Climate;
import net.minecraft.world.level.biome.OverworldBiomeBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(OverworldBiomeBuilder.class)
abstract class OverworldVegetationBiomeMixin {
    @Unique private static final ResourceKey<Biome> SHRUBLAND =
            ResourceKey.create(Registries.BIOME, Identifier.parse("sofronpack:shrubland"));
    @Unique private static final ResourceKey<Biome> RAINFOREST =
            ResourceKey.create(Registries.BIOME, Identifier.parse("sofronpack:rainforest"));

    @Unique private static final ResourceKey<Biome> FIR_TAIGA = ResourceKey.create(Registries.BIOME, Identifier.parse("sofronpack:old_growth_fir_taiga"));

    @Unique private static final ResourceKey<Biome> REDWOOD = ResourceKey.create(Registries.BIOME, Identifier.parse("sofronpack:redwood_forest"));
    @Unique private static final ResourceKey<Biome> LAVENDER = ResourceKey.create(Registries.BIOME,Identifier.parse("sofronpack:lavender_fields"));
    @Unique private static final ResourceKey<Biome> CYPRESS = ResourceKey.create(Registries.BIOME,Identifier.parse("sofronpack:cypress_hills"));
    @Unique private static final ResourceKey<Biome> ISLAND = ResourceKey.create(Registries.BIOME,Identifier.parse("sofronpack:tropical_island"));

    @Inject(method="pickPlateauBiome",at=@At("HEAD"),cancellable=true)
    private void sofronpack$cypress(int t,int h,Climate.Parameter w,CallbackInfoReturnable<ResourceKey<Biome>> result){
        if(t==3 && h==2 && w.max()>0) result.setReturnValue(CYPRESS);
    }

    @Inject(method="addSurfaceBiome",at=@At("HEAD"),cancellable=true)
    private void sofronpack$islands(java.util.function.Consumer<com.mojang.datafixers.util.Pair<Climate.ParameterPoint,ResourceKey<Biome>>> output,
            Climate.Parameter t,Climate.Parameter h,Climate.Parameter c,Climate.Parameter e,Climate.Parameter w,float offset,
            ResourceKey<Biome> biome,org.spongepowered.asm.mixin.injection.callback.CallbackInfo ci){
        // The coastal islet terrain also occupies ordinary warm coastal climate slots.
        if (biome.equals(net.minecraft.world.level.biome.Biomes.BEACH) && t.min() >= 2000L) {
            for (float depth : new float[]{0, 1})
                output.accept(com.mojang.datafixers.util.Pair.of(
                        Climate.parameters(t, h, c, e, Climate.Parameter.point(depth), w, offset), ISLAND));
            ci.cancel();
            return;
        }
        if(!biome.equals(net.minecraft.world.level.biome.Biomes.MUSHROOM_FIELDS)) return;
        for(float depth : new float[]{0,1}){
            var d=Climate.Parameter.point(depth);
            output.accept(com.mojang.datafixers.util.Pair.of(Climate.parameters(Climate.Parameter.span(-1,0.2f),h,c,e,d,w,offset),biome));
            output.accept(com.mojang.datafixers.util.Pair.of(Climate.parameters(Climate.Parameter.span(0.2f,1),h,c,e,d,w,offset),ISLAND));
        }
        ci.cancel();
    }

    @Inject(method = "pickMiddleBiome", at = @At("RETURN"), cancellable = true)
    private void sofronpack$firTaiga(int temperature, int humidity, Climate.Parameter weirdness, CallbackInfoReturnable<ResourceKey<Biome>> result) {
        if (net.minecraft.world.level.biome.Biomes.OLD_GROWTH_SPRUCE_TAIGA.equals(result.getReturnValue()) && (weirdness.min() < -4000L || (weirdness.min() >= 0 && weirdness.min() < 4000L))) result.setReturnValue(FIR_TAIGA);
    }

    // Assign warm inland climate slots while vanilla builds the Overworld climate index.
    @Inject(method = "pickMiddleBiome", at = @At("HEAD"), cancellable = true)
    private void sofronpack$warmBiomes(int temperature, int humidity, Climate.Parameter weirdness,
                                       CallbackInfoReturnable<ResourceKey<Biome>> result) {
        if (temperature == 1 && humidity == 3 && weirdness.min() >= 0) result.setReturnValue(REDWOOD);
        if (temperature == 2 && humidity == 2 && weirdness.min() >= 0) result.setReturnValue(LAVENDER);
        if (temperature != 3) return;
        if (humidity == 1 && weirdness.min() >= 0) result.setReturnValue(SHRUBLAND);
        if (humidity == 4 && weirdness.max() < 0) result.setReturnValue(RAINFOREST);
    }
}
