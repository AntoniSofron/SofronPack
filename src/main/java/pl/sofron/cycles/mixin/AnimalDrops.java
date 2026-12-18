package pl.sofron.cycles.mixin;

import java.util.function.*;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.*;
import net.minecraft.world.RandomizableContainer;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.*;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.level.storage.loot.predicates.BonusLevelTableCondition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import pl.sofron.cycles.Cycles;
import pl.sofron.terralab.trees.TreeWoodContent;
import static pl.sofron.cycles.CalendarRules.Animal.*;

@Mixin(BonusLevelTableCondition.class)
abstract class RatApples {
    @ModifyExpressionValue(method="test(Lnet/minecraft/world/level/storage/loot/LootContext;)Z",
            at=@At(value="INVOKE",target="Ljava/lang/Float;floatValue()F"))
    private float cycleApple(float chance,LootContext ctx) {
        double rate=Cycles.bonus(RAT);
        // The apple pool starts at 0.5%, unlike the sapling (5%) and stick (2%) pools.
        if (rate<=0 || ((BonusLevelTableCondition)(Object)this).values().getFirst()!=.005f) return chance;
        var state=ctx.getOptional(LootContextParams.BLOCK_STATE);
        return state!=null && state.is(TreeWoodContent.APPLE.leaves()) ? (float)(chance*(1+rate)) : chance;
    }
}

@Mixin(Block.class)
abstract class RatBerries {
    @ModifyVariable(method="dropFromBlockInteractLootTable",at=@At("HEAD"),argsOnly=true)
    private static BiConsumer<ServerLevel,ItemStack> cycleFruit(BiConsumer<ServerLevel,ItemStack> out,
            ServerLevel world,ResourceKey<LootTable> key) {
        if ((!key.equals(BuiltInLootTables.HARVEST_SWEET_BERRY_BUSH) && !key.equals(BuiltInLootTables.HARVEST_CAVE_VINE))
                || !Cycles.chance(world.getRandom(),RAT)) return out;
        return (level,item)->{var extra=item.copy(); out.accept(level,item); out.accept(level,extra);};
    }
}

@Mixin(LivingEntity.class)
abstract class RoosterLoot {
    @ModifyVariable(method="dropFromLootTable(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/damagesource/DamageSource;ZLnet/minecraft/resources/ResourceKey;Ljava/util/function/Consumer;)V",
            at=@At("HEAD"),argsOnly=true)
    private Consumer<ItemStack> cycleLoot(Consumer<ItemStack> out,ServerLevel level) {
        if (!((Object)this instanceof Mob) || Cycles.bonus(ROOSTER)<=0) return out;
        return stack->{
            int extra=Cycles.roll(level.getRandom(),stack.getCount()*Cycles.bonus(ROOSTER));
            var copy=extra>0 ? stack.copy() : ItemStack.EMPTY;
            out.accept(stack);
            while (extra>0) {
                int n=Math.min(extra,copy.getMaxStackSize());
                out.accept(copy.copyWithCount(n));
                extra-=n;
            }
        };
    }
}

@Mixin(RandomizableContainer.class)
interface PigChest {
    // This invocation exists only during the one-time unpack, after the loot key has been cleared.
    @Inject(method="unpackLootTable",at=@At(value="INVOKE",shift=At.Shift.AFTER,
        target="Lnet/minecraft/world/level/storage/loot/LootTable;fill(Lnet/minecraft/world/Container;Lnet/minecraft/world/level/storage/loot/LootParams;J)V"))
    private void cycleTreasure(Player player,CallbackInfo ci) {
        if (!(this instanceof ChestBlockEntity chest) || !(player instanceof ServerPlayer p)
                || p.isSpectator() || !Cycles.chance(p.getRandom(),PIG)) return;
        var book=new ItemStack(Items.ENCHANTED_BOOK);
        book.enchant(p.registryAccess().getOrThrow(Enchantments.MENDING),1);
        int slot=0;
        for (var stack:new ItemStack[]{new ItemStack(Items.DIAMOND),new ItemStack(Items.EMERALD),book}) {
            while (slot<chest.getContainerSize() && !chest.getItem(slot).isEmpty()) slot++;
            if (slot<chest.getContainerSize()) chest.setItem(slot++,stack);
            else Block.popResource(p.level(),chest.getBlockPos().above(),stack);
        }
        chest.setChanged();
    }
}
