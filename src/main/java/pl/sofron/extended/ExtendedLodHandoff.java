package pl.sofron.extended;

/** Horizontal distances, in chunks. The near exclusion applies even while chunks load. */
public final class ExtendedLodHandoff {
    private ExtendedLodHandoff() {}

    public static float overlap(int renderChunks) {
        return Math.min(2f, Math.max(2, renderChunks) / 8f);
    }

    public static float nearStartChunks(int renderChunks) {
        return Math.max(2, renderChunks) - overlap(renderChunks);
    }

    public static float nearStartChunks(int renderChunks, double playerY) {
        float ground = nearStartChunks(renderChunks);
        float t = (float)Math.clamp((playerY - 512.0) / 32.0, 0.0, 1.0);
        return ground - Math.max(0f, ground - 16f) * t * t * (3f - 2f * t);
    }

    public static boolean hidden(double horizontalChunks, int renderChunks) {
        return horizontalChunks < nearStartChunks(renderChunks);
    }
}
