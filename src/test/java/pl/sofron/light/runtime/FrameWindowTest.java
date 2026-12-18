package pl.sofron.light.runtime;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class FrameWindowTest {
    @Test void countsStallsAcrossReportBoundariesAndResetsBetweenWorlds() {
        var frames = new FrameWindow();
        long t = 1;
        for (int i=0; i<100; i++, t+=10_000_000) frames.record(t,t+100,t+200);
        frames.record(t+=50_000_000,t+500_000,t+2_000_000);
        var out = new StringBuilder();
        frames.appendAndRestart(out);
        assertTrue(out.toString().contains("frameP99MsCeilCapped1000=10\n"));
        assertTrue(out.toString().contains("framesAtLeast50ms=1\n"));
        assertTrue(out.toString().contains("lodPrepareMaxMs=1.5\n"));
        frames.record(t+=50_000_000,t,t);
        out.setLength(0);
        frames.appendAndRestart(out);
        assertTrue(out.toString().contains("framesAtLeast50ms=1\n"));
        frames.reset();
        out.setLength(0);
        frames.appendAndRestart(out);
        assertTrue(out.toString().contains("worldFrameIntervals=0\n"));
    }
}
