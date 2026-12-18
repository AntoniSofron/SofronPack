package pl.sofron.cycles.mixin;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.WaterFogEnvironment;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.sofron.cycles.Cycles;
import static pl.sofron.cycles.CalendarRules.Animal.SNAKE;

@Mixin(WaterFogEnvironment.class)
abstract class SnakeFog {
    @Inject(method="setupFog",at=@At("RETURN"))
    private void cycleVision(FogData fog,Camera camera,ClientLevel level,float distance,
            net.minecraft.client.DeltaTracker tracker,CallbackInfo ci) {
        float factor=(float)(1+Cycles.bonus(level,SNAKE));
        fog.environmentalStart*=factor;
        fog.environmentalEnd*=factor;
        fog.skyEnd*=factor;
        fog.cloudEnd*=factor;
    }
}
