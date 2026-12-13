package pl.sofron.extended;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExtendedLodHandoffTest {
    @Test void groundOverlapIsAtMostTwoChunks() {
        assertEquals(7f, ExtendedLodHandoff.nearStartChunks(8), 1e-6f);
        assertEquals(14f, ExtendedLodHandoff.nearStartChunks(16), 1e-6f);
        assertEquals(22f, ExtendedLodHandoff.nearStartChunks(24), 1e-6f);
        assertEquals(30f, ExtendedLodHandoff.nearStartChunks(32), 1e-6f);
        assertTrue(ExtendedLodHandoff.hidden(13.999, 16));
        assertFalse(ExtendedLodHandoff.hidden(14, 16));
        assertFalse(ExtendedLodHandoff.hidden(15, 16));
    }

    @Test void onlyHighFlightMovesTheSeamInward() {
        for (double y : new double[]{-64, 0, 80, 512}) {
            assertEquals(30f, ExtendedLodHandoff.nearStartChunks(32, y));
        }
        assertEquals(23f, ExtendedLodHandoff.nearStartChunks(32, 528));
        assertEquals(16f, ExtendedLodHandoff.nearStartChunks(32, 544));
        assertEquals(16f, ExtendedLodHandoff.nearStartChunks(32, 1024));
        assertEquals(7f, ExtendedLodHandoff.nearStartChunks(8, 1024));
        assertEquals(2f, ExtendedLodHandoff.overlap(32));
    }
}
