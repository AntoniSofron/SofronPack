package pl.sofron.terralab.soil;

import net.fabricmc.fabric.api.event.lifecycle.v1.ServerChunkEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.SlabType;

public final class CoveredSoil {
    public static boolean organic(BlockState state) {
        return state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.PODZOL) || state.is(Blocks.MYCELIUM);
    }

    public static boolean covering(BlockState state) {
        return state.getBlock() instanceof SlabBlock && state.getValue(SlabBlock.TYPE) != SlabType.TOP;
    }

    static void register() {
        ServerChunkEvents.CHUNK_LOAD.register((level, chunk, generated) -> {
            var cursor = new BlockPos.MutableBlockPos();
            var sections = chunk.getSections();
            for (int section = 0; section < sections.length; section++) {
                var blocks = sections[section];
                if (!blocks.maybeHas(CoveredSoil::organic)) continue;
                boolean inside = blocks.maybeHas(CoveredSoil::covering);
                boolean above = section+1 < sections.length && sections[section+1].maybeHas(CoveredSoil::covering);
                if (!inside && !above) continue;
                for (int y = inside ? 0 : 15; y < 16; y++)
                    for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                        if (!organic(blocks.getBlockState(x,y,z))) continue;
                        cursor.set(chunk.getPos().getMinBlockX()+x, level.getMinY()+16*section+y, chunk.getPos().getMinBlockZ()+z);
                        if (covering(chunk.getBlockState(cursor.above())))
                            chunk.setBlockState(cursor, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
                    }
            }
        });
    }
}
