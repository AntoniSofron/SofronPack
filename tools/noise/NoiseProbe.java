package pl.sofron.bench;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.status.ChunkStatus;

import java.util.Locale;
import java.util.zip.CRC32C;

public final class NoiseProbe implements ModInitializer {
    private boolean ran;

    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (ran) return;
            ran = true;
            var level = server.overworld();
            measure(level, 512, 384, 2); // Warm the world generator and its workers.
            measure(level, -1900, 2900, 6);
            measure(level, 1400, -2400, 6);
            server.halt(false);
        });
    }

    private static void measure(ServerLevel level, int startX, int startZ, int side) {
        long nanos = 0;
        var hash = new CRC32C();
        byte[] row = new byte[16 * Integer.BYTES];
        for (int cz = startZ; cz < startZ + side; cz++) {
            for (int cx = startX; cx < startX + side; cx++) {
                long start = System.nanoTime();
                var chunk = level.getChunkSource().getChunk(cx, cz, ChunkStatus.TERRAIN, true);
                nanos += System.nanoTime() - start;
                for (var section : chunk.getSections()) {
                    for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            int id = Block.getId(section.getBlockState(x, y, z));
                            for (int b = 0; b < Integer.BYTES; b++)
                                row[x * Integer.BYTES + b] = (byte)(id >>> (b * 8));
                        }
                        hash.update(row, 0, row.length);
                    }
                }
            }
        }
        System.out.printf(Locale.ROOT, "NOISE_RESULT seed=%d x=%d z=%d chunks=%d crc=%08x ms=%.1f%n",
                level.getSeed(), startX, startZ, side * side, hash.getValue(), nanos / 1e6);
    }
}
