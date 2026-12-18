package pl.sofron.cycles.mixin;

import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import pl.sofron.cycles.Cycles;
import static pl.sofron.cycles.CalendarRules.Animal.HORSE;

@Mixin(Entity.class)
abstract class HorseMovement {
    // Scale displacement once, before collisions. Never feed the multiplier back into velocity.
    @ModifyVariable(method="move",at=@At("HEAD"),argsOnly=true,index=2)
    private Vec3 cycleTravel(Vec3 delta,MoverType type) {
        if (type!=MoverType.SELF) return delta;
        Entity e=(Entity)(Object)this;
        double rate=Cycles.bonus(e.level(),HORSE);
        if (rate<=0) return delta;
        boolean vertical=false;
        if (e instanceof Player p) {
            if (p.isPassenger()) return delta;
            vertical=p.getAbilities().flying || p.isFallFlying() || p.isInWater() || p.isInLava() || p.onClimbable();
        } else if (e.getControllingPassenger() instanceof Player || e.getFirstPassenger() instanceof Player) {
            vertical=e.getType()==EntityTypes.HAPPY_GHAST || e.isUnderWater();
        } else return delta;
        return delta.multiply(1+rate,vertical ? 1+rate : 1,1+rate);
    }
}
