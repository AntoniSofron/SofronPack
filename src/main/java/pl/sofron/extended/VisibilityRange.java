package pl.sofron.extended;

/** Horizontal visibility in chunks. The integrated server only reads the preparation radius. */
public final class VisibilityRange {
    private static volatile int preparation = 32;
    private double current = Double.NaN;

    private static final int[] BANDS = {48, 64, 128, 64, 48, 32, 32, 32};

    public static float target(long clock, float rain, float thunder, boolean snow) {
        // Overworld tick 0 = 06:00, noon = 6000, midnight = 18000.
        int clear = BANDS[Math.floorMod(clock, 24000) / 3000];
        float precipitation = 1f - (snow ? .75f : .5f) * Math.clamp(rain, 0f, 1f);
        return clear * precipitation * (1f - .5f * Math.clamp(thunder, 0f, 1f));
    }

    /** Smoothstep of the interpolated camera height, with zero slope at both limits. */
    public static double surfaceWeight(double cameraY) {
        double t = Math.clamp(cameraY / 60.0, 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    public static float atHeight(float surfaceChunks, double cameraY) {
        return (float)(ExtendedLodFog.END + (surfaceChunks - ExtendedLodFog.END) * surfaceWeight(cameraY));
    }

    /** Frame-rate independent, including reversals and /time set jumps. */
    public float advance(float target, double seconds) {
        if (!Double.isFinite(current)) current = target;
        current += (target - current) * -Math.expm1(-seconds / 1.25);
        if (Math.abs(current - target) < .02) current = target;
        return (float)current;
    }

    public static void publish(float visible, float destination) {
        float chunks = Math.max(visible, destination);
        // Buffer the next tile before it enters view. Never quantize the visible fade.
        preparation = Math.min(128, 4 * ((int)Math.ceil(chunks / 4) + 1));
    }

    public static int preparationChunks() { return preparation; }
}
