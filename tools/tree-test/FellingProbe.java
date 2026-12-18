package pl.sofron.terralab;

import net.fabricmc.fabric.api.entity.FakePlayer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.world.clock.WorldClocks;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.item.enchantment.Enchantments;
import static pl.sofron.cycles.CalendarRules.Effect.*;
import static pl.sofron.cycles.Cycles.value;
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
            // Only the disposable smoke server runs this probe. Cross two day boundaries
            // via the actual clock and restore it before the other RCON tests.
            var clock=w.registryAccess().getOrThrow(WorldClocks.OVERWORLD);
            long start=w.getOverworldClockTime();
            server.clockManager().setTotalTicks(clock,50L*24000+18000);
            int[] step={0};
            ServerTickEvents.END_SERVER_TICK.register(current -> {
                if (step[0]>=5) return;
                switch (step[0]++) {
                    case 0 -> {
                        if (Math.abs(value(PLANTS)-.44)>1e-8 || Math.abs(value(WOOD_SPAWN)+value(YANG_SPAWN)-.88)>1e-8)
                            throw new AssertionError("Tiger day " + value(PLANTS));
                        current.clockManager().setTotalTicks(clock,56L*24000+10000);
                    }
                    case 1 -> {
                        if (value(PLANTS)!=0 || value(MENDING)<=2) throw new AssertionError("Metal day");
                        var pick=new ItemStack(Items.DIAMOND_PICKAXE);
                        player.setItemInHand(InteractionHand.MAIN_HAND,pick);
                        pick.setDamageValue(100);
                        player.takeXpDelay=0;
                        new ExperienceOrb(w,104,280,104,10).playerTouch(player);
                        if (Math.abs(100-pick.getDamageValue()-10*value(MENDING))>1)
                            throw new AssertionError("XP repair " + pick.getDamageValue());
                        var shovel=new ItemStack(Items.DIAMOND_SHOVEL);
                        shovel.enchant(w.registryAccess().getOrThrow(Enchantments.FORTUNE),3);
                        for (var tool : new ItemStack[]{ItemStack.EMPTY,shovel}) {
                            player.setItemInHand(InteractionHand.MAIN_HAND,tool);
                            for (var block : new Block[]{Blocks.DIRT,Blocks.SAND,Blocks.RED_SAND,Blocks.OAK_LOG}) {
                                for (int n=0;n<64;n++) {
                                    var drops=Block.getDrops(block.defaultBlockState(),w,p,null,player,tool);
                                    if (drops.size()!=1 || !drops.getFirst().is(block.asItem()) || drops.getFirst().getCount()!=1)
                                        throw new AssertionError("Unexpected Fortune drops for " + block + ": " + drops);
                                }
                            }
                        }
                        player.setItemInHand(InteractionHand.MAIN_HAND,pick);
                        int diamonds=0;
                        for (int n=0;n<64;n++) {
                            var stone=Block.getDrops(Blocks.STONE.defaultBlockState(),w,p,null,player,pick);
                            if (stone.size()!=1 || !stone.getFirst().is(Items.COBBLESTONE) || stone.getFirst().getCount()!=1)
                                throw new AssertionError("Stone drops " + stone);
                            diamonds+=Block.getDrops(Blocks.DIAMOND_ORE.defaultBlockState(),w,p,null,player,pick).getFirst().getCount();
                        }
                        if (diamonds<=64 || pick.isEnchanted()) throw new AssertionError("Fortune " + diamonds);
                        pick.enchant(w.registryAccess().getOrThrow(Enchantments.SILK_TOUCH),1);
                        for (int n=0;n<16;n++) {
                            var drop=Block.getDrops(Blocks.DIAMOND_ORE.defaultBlockState(),w,p,null,player,pick).getFirst();
                            if (!drop.is(Items.DIAMOND_ORE) || drop.getCount()!=1) throw new AssertionError("Silk Touch");
                        }
                        player.setItemInHand(InteractionHand.MAIN_HAND,axe);
                        current.clockManager().setTotalTicks(clock,4000); // Rat day, Snake hour

                    }
                    case 2 -> {
                        var pick=new ItemStack(Items.DIAMOND_PICKAXE);
                        var silk=pick.copy();
                        silk.enchant(w.registryAccess().getOrThrow(Enchantments.SILK_TOUCH),1);
                        var wheat=((net.minecraft.world.level.block.CropBlock)Blocks.WHEAT).getStateForAge(7);
                        int ores=0, crops=0;
                        for (int i=0;i<256;i++) {
                            var ore=Blocks.DIAMOND_ORE.defaultBlockState();
                            ores+=Block.getDrops(ore,w,p,null,player,pick).stream().mapToInt(ItemStack::getCount).sum();
                            var intact=Block.getDrops(ore,w,p,null,player,silk);
                            if (intact.size()!=1 || !intact.getFirst().is(Items.DIAMOND_ORE) || intact.getFirst().getCount()!=1)
                                throw new AssertionError("Snake duplicated Silk Touch");
                            crops+=Block.getDrops(wheat,w,p,null,player,ItemStack.EMPTY).stream()
                                    .filter(stack->stack.is(Items.WHEAT)).mapToInt(ItemStack::getCount).sum();
                            for (Block block:new Block[]{Blocks.DIRT,Blocks.SAND,Blocks.OAK_LOG}) {
                                var d=Block.getDrops(block.defaultBlockState(),w,p,null,player,ItemStack.EMPTY);
                                if (d.size()!=1 || d.getFirst().getCount()!=1) throw new AssertionError("Snake/Rat "+block);
                            }
                        }
                        if (ores<=256 || crops<=256 || ores>=512 || crops>=512) throw new AssertionError(ores+"/"+crops);
                        System.out.println("PASS: Rat wheat "+crops+", Snake diamonds "+ores+", ordinary blocks and Silk Touch");
                        current.clockManager().setTotalTicks(clock,11L*24000+10000);
                    }
                    case 3 -> {
                        int wins=0;
                        var mending=w.registryAccess().getOrThrow(Enchantments.MENDING);
                        for (int i=0;i<128;i++) {
                            var chest=new net.minecraft.world.level.block.entity.ChestBlockEntity(p,Blocks.CHEST.defaultBlockState());
                            chest.setLevel(w);
                            chest.setLootTable(net.minecraft.world.level.storage.loot.BuiltInLootTables.VILLAGE_SHEPHERD);
                            chest.unpackLootTable(player);
                            if (chest.countItem(Items.DIAMOND)>0) {
                                wins++;
                                boolean book=false;
                                for (int j=0;j<chest.getContainerSize();j++) {
                                    var item=chest.getItem(j);
                                    if (item.is(Items.ENCHANTED_BOOK) && net.minecraft.world.item.enchantment.EnchantmentHelper
                                            .getEnchantmentsForCrafting(item).getLevel(mending)==1) book=true;
                                }
                                if (!book || chest.countItem(Items.EMERALD)<1) throw new AssertionError("Pig incomplete");
                            }
                            chest.clearContent();
                            chest.unpackLootTable(player);
                            if (!chest.isEmpty()) throw new AssertionError("Pig repeated");
                        }
                        if (wins==0 || wins==128) throw new AssertionError("Pig "+wins);
                        System.out.println("PASS: Pig sets "+wins+" and no repeat");
                        current.clockManager().setTotalTicks(clock,start);
                    }
                    case 4 -> {
                        if (value(MENDING)!=0 || value(FORTUNE)!=0) throw new AssertionError("Metal persisted");
                        System.out.println("PASS: celestial clock, XP repair, Fortune, Silk Touch and reset");
                    }
                }
            });
        });
    }
}
