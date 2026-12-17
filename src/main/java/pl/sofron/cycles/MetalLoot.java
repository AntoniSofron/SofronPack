package pl.sofron.cycles;

import java.util.List;
import java.util.function.Supplier;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.*;
import net.minecraft.world.item.enchantment.*;
import static pl.sofron.cycles.CalendarRules.Effect.FORTUNE;

public final class MetalLoot {
    // Limit the virtual level to one player loot roll, including empty-hand mining.
    private static final ThreadLocal<MetalLoot> ACTIVE = new ThreadLocal<>();
    private final ItemInstance tool;
    private final int level;
    private boolean consulted;

    private MetalLoot(ItemInstance tool,int level) {
        this.tool=tool;
        this.level=level;
    }

    public static int effective(int original,Holder<Enchantment> enchantment,ItemInstance item) {
        if (Cycles.value(FORTUNE)==0 || !enchantment.is(Enchantments.FORTUNE)) return original;
        MetalLoot roll=ACTIVE.get();
        if (roll==null || roll.tool!=item) return original;
        roll.consulted=true;
        return Math.max(original,roll.level);
    }

    public static List<ItemStack> drops(ServerLevel world,ItemInstance tool,Supplier<List<ItemStack>> vanilla) {
        var registry=world.registryAccess();
        if (EnchantmentHelper.getItemEnchantmentLevel(registry.getOrThrow(Enchantments.SILK_TOUCH),tool)>0)
            return vanilla.get();
        int level=Math.max(EnchantmentHelper.getItemEnchantmentLevel(registry.getOrThrow(Enchantments.FORTUNE),tool),
                Cycles.roll(world.getRandom(),Cycles.value(FORTUNE)));
        if (level==0) return vanilla.get();
        var previous=ACTIVE.get();
        var roll=new MetalLoot(tool,level);
        ACTIVE.set(roll);
        List<ItemStack> result;
        try {
            result=vanilla.get();
        } finally {
            if (previous==null) ACTIVE.remove();
            else ACTIVE.set(previous);
        }
        // Only plain, stackable, single-item drops can receive the fallback ore bonus.
        if (!roll.consulted && result.size()==1) {
            ItemStack stack=result.getFirst();
            if (stack.getCount()==1 && stack.isStackable() && stack.getComponentsPatch().isEmpty()) {
                int count=Math.min(stack.getMaxStackSize(),Math.max(1,world.getRandom().nextInt(level+2)));
                if (count>1) return List.of(stack.copyWithCount(count));
            }
        }
        return result;
    }
}
