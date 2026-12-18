package pl.sofron.extended.client;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LodTileOffsetTest {
    @Test void preservesCornersAndRelativeCoordinatesAtBothWorldBorders() {
        for (double camera : new double[]{-29999984.25, -64.1, -32, -0.01, 0, 31.999, 32, 29999984.75}) {
            int anchor = LodTileOffset.anchor(camera);
            float local = (float)(anchor * 64.0 - camera);
            for (int x=-34; x<=34; x++) for (int z=-34; z<=34; z++) {
                int base = LodTileOffset.encode(anchor+x, anchor+z, anchor, anchor);
                for (int corner=0; corner<4; corner++) {
                    int id = base + corner;
                    assertEquals(corner, id & 3);
                    assertEquals((anchor+x)*64.0-camera, local+(((id>>2)&255)-128)*64, 0.00025);
                    assertEquals((anchor+z)*64.0-camera, local+(((id>>10)&255)-128)*64, 0.00025);
                }
            }
        }
    }
}
