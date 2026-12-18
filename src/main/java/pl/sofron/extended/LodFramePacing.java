package pl.sofron.extended;

/** Render thread writes, integrated server reads. No client class dependencies.
 * Lower background throughput on slow frames, never reduce coverage or detail. */
public final class LodFramePacing {
    private static volatile long pressureUntil;
    private static long lastFrame;
    private static int slowFrames;

    private LodFramePacing() {}

    public static boolean beginFrame(long now) {
        long dt = now - lastFrame;
        lastFrame = now;
        if (dt <= 0 || dt > 1_000_000_000L) slowFrames = 0;
        else if (dt > 22_000_000L) {
            slowFrames = Math.min(3, slowFrames + 1);
            if (dt >= 40_000_000L || slowFrames >= 3) pressureUntil = now + 450_000_000L;
        } else if (slowFrames > 0) slowFrames--;
        return pressured(now);
    }

    static boolean pressured(long now) {
        long end = pressureUntil;
        return end != 0 && end - now > 0;
    }
}
