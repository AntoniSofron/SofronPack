package pl.sofron.cycles.mixin;

import java.util.List;
import com.llamalad7.mixinextras.injector.*;
import com.llamalad7.mixinextras.injector.wrapoperation.*;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.ai.goal.RunAroundLikeCrazyGoal;
import net.minecraft.world.entity.animal.feline.*;
import net.minecraft.world.entity.animal.parrot.Parrot;
import net.minecraft.world.entity.animal.wolf.Wolf;
import net.minecraft.world.inventory.EnchantmentMenu;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import pl.sofron.cycles.Cycles;
import static pl.sofron.cycles.CalendarRules.Animal.*;

@Mixin({Wolf.class,Cat.class,Parrot.class,Ocelot.class,net.minecraft.world.entity.animal.nautilus.AbstractNautilus.class})
abstract class DogTaming {
    @WrapOperation(method={"tryToTame","mobInteract"},at=@At(value="INVOKE",
            target="Lnet/minecraft/util/RandomSource;nextInt(I)I"))
    private int cycleTame(RandomSource rng,int bound,Operation<Integer> op) {
        double rate=Cycles.bonus(DOG);
        if (rate<=0 || (bound!=3 && bound!=10)) return op.call(rng,bound);
        return rng.nextDouble()*bound<1+rate ? 0 : 1;
    }
}

@Mixin(RunAroundLikeCrazyGoal.class)
abstract class DogHorseTaming {
    @ModifyExpressionValue(method="tick",at=@At(value="INVOKE",
            target="Lnet/minecraft/world/entity/animal/equine/AbstractHorse;getTemper()I"))
    private int cycleTemper(int temper) {
        return temper+Cycles.roll(horse.getRandom(),temper*Cycles.bonus(DOG));
    }
    @Shadow @Final private net.minecraft.world.entity.animal.equine.AbstractHorse horse;
}

@Mixin(EnchantmentMenu.class)
abstract class MonkeyEnchanting {
    @Shadow @Final private RandomSource random;
    // Vanilla reseeds this RNG per slot for both the preview and the actual enchantment.
    @ModifyReturnValue(method="getEnchantmentList",at=@At("RETURN"))
    private List<EnchantmentInstance> cycleUpgrade(List<EnchantmentInstance> list) {
        if (Cycles.bonus(MONKEY)<=0) return list;
        for (int i=0;i<list.size();i++) {
            var e=list.get(i);
            if (e.level()<e.enchantment().value().getMaxLevel() && Cycles.chance(random,MONKEY))
                list.set(i,new EnchantmentInstance(e.enchantment(),e.level()+1));
        }
        return list;
    }
}
