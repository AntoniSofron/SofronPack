package pl.sofron.cycles;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import pl.sofron.terralab.rice.WildRiceCropBlock;
import static pl.sofron.cycles.CalendarRules.Animal.*;

public final class AnimalLoot {
    private static boolean ripe(BlockState state) {
        Block b=state.getBlock();
        if (b instanceof CropBlock crop) return crop.isMaxAge(state);
        if (b instanceof WildRiceCropBlock) return state.getValue(WildRiceCropBlock.AGE)==7;
        if (b instanceof CocoaBlock) return state.getValue(CocoaBlock.AGE)==2;
        if (b instanceof NetherWartBlock) return state.getValue(NetherWartBlock.AGE)==3;
        if (b instanceof SweetBerryBushBlock) return state.getValue(SweetBerryBushBlock.AGE)>=2;
        return b instanceof CaveVines || b==Blocks.MELON;
    }

    public static List<ItemStack> harvest(ServerLevel level,BlockState state,List<ItemStack> drops) {
        if (drops.isEmpty()) return drops;
        boolean ore=Cycles.bonus(SNAKE)>0 && state.is(BlockTags.ORES);
        if (!ore && !(Cycles.bonus(RAT)>0 && ripe(state))) return drops;
        // Never duplicate a placeable ore (Silk Touch) or an intact melon.
        if (ore || state.is(Blocks.MELON)) {
            for (var stack:drops) if (stack.is(state.getBlock().asItem())) return drops;
        }
        if (!Cycles.chance(level.getRandom(),ore ? SNAKE : RAT)) return drops;
        var result=new ArrayList<>(drops);
        for (var stack:drops) if (!stack.isEmpty()) result.add(stack.copy());
        return result;
    }
}
