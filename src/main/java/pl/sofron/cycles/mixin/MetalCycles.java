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
import net.minecraft.core.Holder;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import pl.sofron.cycles.MetalLoot;

@Mixin(Block.class)
abstract class DropCycles {
    @WrapMethod(method="getDrops")
    private static List<ItemStack> cycleDrops(BlockState state,ServerLevel world,BlockPos pos,BlockEntity blockEntity,
            Entity breaker,ItemInstance tool,Operation<List<ItemStack>> call) {
        if (!(breaker instanceof ServerPlayer) || blockEntity!=null || state.hasBlockEntity())
            return call.call(state,world,pos,blockEntity,breaker,tool);
        List<ItemStack> drops=value(FORTUNE)==0 ? call.call(state,world,pos,blockEntity,breaker,tool)
                : MetalLoot.drops(world,tool,() -> call.call(state,world,pos,blockEntity,breaker,tool));
        return pl.sofron.cycles.AnimalLoot.harvest(world,state,drops);
    }
}

@Mixin(EnchantmentHelper.class)
abstract class FortuneCycles {
    @ModifyReturnValue(method="getItemEnchantmentLevel",at=@At("RETURN"))
    private static int cycleFortune(int natural,Holder<Enchantment> enchantment,ItemInstance item) {
        return MetalLoot.effective(natural,enchantment,item);
    }
}

@Mixin(ItemStack.class)
abstract class WearCycles {
    @ModifyReturnValue(method="processDurabilityChange",at=@At("RETURN"))
    private int cycleDurability(int wear,int amount,ServerLevel level,ServerPlayer player) {
        return wear>0 && value(DURABILITY)>0 ? Cycles.roll(level.getRandom(),wear*Math.max(0,1-value(DURABILITY))) : wear;
    }
}

@Mixin(ExperienceOrb.class)
abstract class RepairCycles {
    @Inject(method="repairPlayerItems",at=@At("HEAD"),cancellable=true)
    private void cycleMend(ServerPlayer player,int amount,CallbackInfoReturnable<Integer> cir) {
        if (value(MENDING)<=0) return;
        var random=player.getRandom();
        var mending=player.registryAccess().getOrThrow(Enchantments.MENDING);
        while (amount>0) {
            ItemStack selected=ItemStack.EMPTY;
            int eligible=0;
            for (var slot:EquipmentSlot.VALUES) {
                ItemStack stack=player.getItemBySlot(slot);
                if (stack.isDamaged() && random.nextInt(++eligible)==0) selected=stack;
            }
            if (eligible==0) break;
            double rate=value(MENDING);
            if (EnchantmentHelper.getItemEnchantmentLevel(mending,selected)>0)
                rate=Math.max(rate,EnchantmentHelper.modifyDurabilityToRepairFromXp(player.level(),selected,1));
            int damage=selected.getDamageValue();
            int cost=Math.min(amount,(int)Math.ceil(damage/rate));
            double expected=Math.min(damage,rate*cost);
            int repair=(int)expected;
            if (random.nextDouble()<expected-repair) repair++;
            selected.setDamageValue(damage-repair);
            amount-=cost;
        }
        cir.setReturnValue(amount);
    }
}
