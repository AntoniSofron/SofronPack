package pl.sofron.extended;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Random;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LodPerformanceTest {
    @Test void borrowedMeshesPackIdenticallyAndNextBuildCannotOverwriteUpload() {
        var chunks = new ExtendedVoxelStore.VoxelChunk[36];
        var cells = new short[256 * 32];
        var rng = new Random(42);
        for (int i = 0; i < cells.length; i++)
            cells[i] = (short)(i < 256 * 16 || rng.nextInt(7) == 0 ? 1 : 0);
        chunks[7] = ExtendedVoxelStore.encode(0, 0, 0, 32,
                new String[]{"minecraft:air", "minecraft:stone"}, cells);
        var uv = new ExtendedVoxelMesher.MaterialUV(0, 0, 1, 1, 0xffffff, false);
        ExtendedVoxelMesher.MaterialResolver materials = (id, dir) -> uv;
        var a = new ExtendedVolumeMesh().build(chunks, new int[36], materials).vertices();
        var b = new ExtendedSurfaceMesh().build(0L, chunks, materials).vertices();
        assertTrue(a.hasRemaining() && b.hasRemaining());
        var combined = ByteBuffer.allocateDirect(a.remaining() + b.remaining()).order(ByteOrder.nativeOrder());
        var expected = ExtendedPackedQuads.pack(combined.put(a).put(b).flip());
        var volume = new ExtendedVolumeMesh(true);
        var surface = new ExtendedSurfaceMesh(true);
        var packed = ExtendedPackedQuads.packParts(volume.build(chunks, new int[36], materials).vertices(),
                surface.build(0L, chunks, materials).vertices(), null);
        assertEquals(expected, packed);
        chunks[8] = chunks[7];
        volume.build(chunks, new int[36], materials);
        surface.build(0L, chunks, materials);
        assertEquals(expected, packed);
    }

    @Test void codecReusesScratchAcrossDifferentSizesWithoutLeakingTailBits() {
        var rng = new Random(17);
        for (int count : new int[]{98304, 512, 3072, 4096, 256, 65536}) {
            for (int palette : new int[]{256, 3, 1, 17}) {
                short[] cells = new short[count];
                for (int i = 0; i < count - 39; i++) cells[i] = (short)rng.nextInt(palette);
                byte[] encoded = ExtendedVoxelCodec.encode(cells, palette);
                ExtendedVoxelCodec.encode(new short[4096], 2);
                assertArrayEquals(cells, ExtendedVoxelCodec.decode(encoded, count, palette));
                assertArrayEquals(encoded, ExtendedVoxelCodec.encode(cells, palette));
            }
        }
    }
}
