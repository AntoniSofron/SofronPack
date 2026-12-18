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
import net.minecraft.world.food.FoodData;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.level.block.entity.*;

@Mixin(FoodData.class)
abstract class FoodCycles {
    @ModifyVariable(method="addExhaustion",at=@At("HEAD"),argsOnly=true)
    private float cycleHunger(float amount) {
        if (amount<=0) return amount;
        double goat=((FoodData)(Object)this).getSaturationLevel()>0
                ? Cycles.bonus(pl.sofron.cycles.CalendarRules.Animal.GOAT) : 0;
        return (float)(amount*Math.max(0,1-value(HUNGER))/(1+goat));
    }
    // The third increment controls starvation and must keep its original rate.
    @ModifyExpressionValue(method="tick",at={
        @At(value="FIELD",target="Lnet/minecraft/world/food/FoodData;tickTimer:I",opcode=180,ordinal=0),
        @At(value="FIELD",target="Lnet/minecraft/world/food/FoodData;tickTimer:I",opcode=180,ordinal=2)},require=2)
    private int cycleRegen(int timer,ServerPlayer player) {
        return timer+Cycles.roll(player.getRandom(),value(HEAL));
    }
}

@Mixin(AbstractFurnaceBlockEntity.class)
abstract class FurnaceCycles {
    @ModifyExpressionValue(method="serverTick",at=@At(value="FIELD",
        target="Lnet/minecraft/world/level/block/entity/AbstractFurnaceBlockEntity;cookingTimer:I",opcode=180,ordinal=2))
    private static int cycleCook(int step,ServerLevel level) {
        return step+Cycles.roll(level.getRandom(),value(FURNACE));
    }
}

@Mixin(CampfireBlockEntity.class)
abstract class CampfireCycles {
    @ModifyConstant(method="cookTick",constant=@Constant(intValue=1,ordinal=0),
        slice=@Slice(from=@At(value="FIELD",target="Lnet/minecraft/world/level/block/entity/CampfireBlockEntity;cookingProgress:[I")))
    private static int cycleCampfire(int step,ServerLevel level) {
        return step+Cycles.roll(level.getRandom(),value(CAMPFIRE));
    }
}

@Mixin(FishingHook.class)
abstract class FishingCycles {
    @ModifyVariable(method="catchingFish",at=@At(value="FIELD",
        target="Lnet/minecraft/world/entity/projectile/FishingHook;nibble:I",ordinal=0),ordinal=0)
    private int cycleBite(int speed) {
        return speed+Cycles.roll(((FishingHook)(Object)this).getRandom(),speed*value(FISHING));
    }
}
