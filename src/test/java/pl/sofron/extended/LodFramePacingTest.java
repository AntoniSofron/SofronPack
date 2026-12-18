package pl.sofron.extended;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LodFramePacingTest {
    @Test void respondsToSustainedLoadAndHitchesThenReleasesBackgroundWork() {
        long t = 10_000_000_000L;
        assertFalse(LodFramePacing.beginFrame(t));
        for (int i=0; i<10; i++) assertFalse(LodFramePacing.beginFrame(t+=16_666_667));
        assertFalse(LodFramePacing.beginFrame(t+=24_000_000));
        assertFalse(LodFramePacing.beginFrame(t+=24_000_000));
        assertTrue(LodFramePacing.beginFrame(t+=24_000_000));
        for (int i=0; i<20; i++) assertTrue(LodFramePacing.beginFrame(t+=10_000_000));
        assertFalse(LodFramePacing.beginFrame(t+=2_000_000_000L));
        assertTrue(LodFramePacing.beginFrame(t+=60_000_000));
        assertFalse(LodFramePacing.pressured(t+500_000_000));
    }
}
