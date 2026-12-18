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
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.EntityTypeTags;
import static pl.sofron.cycles.CalendarRules.Animal.*;
import static pl.sofron.cycles.Cycles.bonus;
import net.minecraft.world.damagesource.DamageSource;

@Mixin(LivingEntity.class)
abstract class LivingCycles {
    @ModifyVariable(method="hurtServer", at=@At("HEAD"), argsOnly=true, ordinal=0)
    private float cycleDamage(float amount, ServerLevel level, DamageSource source, float original) {
        Object target=this;
        double delta=0;
        if (target instanceof Player) {
            delta=value(INCOMING);
            if (source.is(DamageTypeTags.IS_FIRE)) delta-=value(FIRE_DAMAGE)+bonus(OX);
            if (source.is(DamageTypeTags.IS_FALL)) delta-=value(FALL)+bonus(OX);
            if (source.is(DamageTypeTags.IS_FREEZING)) delta-=value(FREEZING);
            if (source.is(DamageTypeTags.IS_DROWNING)) delta-=value(DROWNING);
            if (source.getEntity() instanceof Mob) delta-=bonus(DRAGON);
        } else if (target instanceof Mob mob && source.getEntity() instanceof Player) {
            delta=value(OUTGOING)+bonus(TIGER);
            if (mob.is(EntityTypeTags.ARTHROPOD)) delta+=bonus(DRAGON);
        }
        return (float)(amount*Math.max(0,1+delta));
    }

    @ModifyVariable(method="knockback(DDDLnet/minecraft/world/damagesource/DamageSource;FZ)V",
            at=@At("HEAD"),argsOnly=true,ordinal=0)
    private double cycleKnockback(double amount) {
        return (Object)this instanceof Player ? amount*Math.max(0,1-value(KNOCKBACK)) : amount;
    }

    @ModifyReturnValue(method="decreaseAirSupply",at=@At("RETURN"))
    private int cycleAir(int result,int before) {
        return result<before && value(AIR)>0 && (Object)this instanceof ServerPlayer p &&
                p.getRandom().nextDouble()<value(AIR) ? before : result;
    }

    @ModifyReturnValue(method="getFrictionInfluencedSpeed",at=@At("RETURN"))
    private float cycleWalk(float speed) {
        if ((Object)this instanceof Player p && p.onGround() && !p.isPassenger() && !p.getAbilities().flying)
            return speed*(float)(1+Cycles.motion(p.level(),WALK));
        return speed;
    }

    @ModifyArg(method="travelInWater", at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/LivingEntity;moveRelative(FLnet/minecraft/world/phys/Vec3;)V"),index=0)
    private float cycleSwim(float speed) {
        return (Object)this instanceof Player p ? speed*(float)(1+Cycles.motion(p.level(),SWIM)) : speed;
    }

    @ModifyReturnValue(method="getJumpPower()F",at=@At("RETURN"))
    private float cycleJump(float power) {
        if (!((Object)this instanceof Player p) || power<=0) return power;
        double bonus=Cycles.motion(p.level(),JUMP)+Cycles.bonus(p.level(),RABBIT);
        if (bonus==0) return power;
        // Solve for takeoff speed using the same gravity and drag as a normal jump.
        double gravity=p.getGravity();
        if (gravity<=0 || gravity<0.01 || power>3) return (float)(power*Math.sqrt(1+bonus));
        double height=0;
        for (double v=power;v>0;v=(v-gravity)*0.98) height+=v;
        double wanted=height*(1+bonus), factor=1, sum=0, loss=0;
        for (int i=0;i<256;i++) {
            sum+=factor;
            double initial=(wanted+loss)/sum;
            double next=(initial*factor-gravity*(1-factor)*49-gravity)*0.98;
            if (next<=0) return (float)initial;
            factor*=0.98;
            loss+=gravity*(1-factor)*49;
        }
        return (float)(power*Math.sqrt(1+bonus));
    }
}
