package pl.sofron.terralab;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

public final class FellingProbe {
    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            var w = server.overworld();
            var p = new BlockPos(104, 280, 104);
            var player = FakePlayer.get(w);
            var axe = new ItemStack(Items.DIAMOND_AXE);
            player.setItemInHand(InteractionHand.MAIN_HAND, axe);
            var b = BuiltInRegistries.BLOCK;
            for (String id : ("minecraft:oak minecraft:spruce minecraft:birch minecraft:acacia minecraft:jungle "
                    + "minecraft:dark_oak minecraft:pale_oak minecraft:poplar minecraft:cherry minecraft:mangrove "
                    + "sofronpack:pine sofronpack:apple sofronpack:fir sofronpack:chestnut sofronpack:palm "
                    + "sofronpack:cypress sofronpack:redwood minecraft:crimson minecraft:warped").split(" ")) {
                System.out.println("Testing felling " + id);
                boolean fungus = id.endsWith("crimson") || id.endsWith("warped");
                var log = b.getValue(Identifier.parse(id + (fungus ? "_stem" : "_log")));
                var leaves = fungus ? (id.endsWith("crimson") ? Blocks.NETHER_WART_BLOCK : Blocks.WARPED_WART_BLOCK)
                        : id.equals("minecraft:poplar") ? Blocks.ORANGE_POPLAR_LEAVES
                        : b.getValue(Identifier.parse(id + "_leaves"));
                if (log == Blocks.AIR || leaves == Blocks.AIR) throw new AssertionError(id);
                for (int i = -1; i <= 2; i++) w.setBlockAndUpdate(p.above(i), log.defaultBlockState());
                w.setBlockAndUpdate(p.offset(1,3,1), log.defaultBlockState());
                w.setBlockAndUpdate(p.offset(1,4,1), leaves.defaultBlockState());
                player.setShiftKeyDown(true);
                player.gameMode.destroyBlock(p);
                if (!w.getBlockState(p).isAir() || !w.getBlockState(p.above()).is(log)) throw new AssertionError("shift " + id);
                player.setShiftKeyDown(false);
                w.setBlockAndUpdate(p, log.defaultBlockState());
                int damage = axe.getDamageValue();
                player.gameMode.destroyBlock(p);
                if (!w.getBlockState(p.below()).is(log) || !w.getBlockState(p.above()).isAir()
                        || !w.getBlockState(p.offset(1,3,1)).isAir() || axe.getDamageValue() - damage < 4)
                    throw new AssertionError("cut " + id + " damage " + (axe.getDamageValue() - damage));
                if (fungus && !w.getBlockState(p.offset(1,4,1)).isAir()) throw new AssertionError("cap " + id);
                w.removeBlock(p.offset(1,4,1), false);
                w.removeBlock(p.below(), false);
            }
            for (int x=0;x<2;x++) for (int z=0;z<2;z++) for (int y=0;y<4;y++)
                w.setBlockAndUpdate(p.offset(x,y,z),Blocks.SPRUCE_LOG.defaultBlockState());
            player.gameMode.destroyBlock(p);
            if (!w.getBlockState(p.above()).is(Blocks.SPRUCE_LOG)) throw new AssertionError("bare pillar");
            w.setBlockAndUpdate(p,Blocks.SPRUCE_LOG.defaultBlockState());
            w.setBlockAndUpdate(p.above(4),Blocks.SPRUCE_LEAVES.defaultBlockState());
            player.gameMode.destroyBlock(p);
            for (int x=0;x<2;x++) for (int z=0;z<2;z++) for (int y=0;y<4;y++)
                if (!w.getBlockState(p.offset(x,y,z)).isAir()) throw new AssertionError("2x2");
            System.out.println("PASS: axe cuts, sneaking, 19 species, trunk base, durability, branches and 2x2");
        });
    }
}
