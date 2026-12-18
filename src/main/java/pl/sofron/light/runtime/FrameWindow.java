package pl.sofron.light.runtime;

/** Client thread only. Render-level intervals, not GPU timestamps. */
final class FrameWindow {
    private final int[] histogram = new int[1001];
    private long previous, elapsed, worst, lights, lod;
    private int count, stalls;

    void record(long start, long lightsDone, long end) {
        long dt = start - previous;
        if (previous != 0 && dt > 0) {
            histogram[(int)Math.min(1000, 1 + (dt - 1) / 1_000_000L)]++;
            if (dt >= 50_000_000L) stalls++;
            count++;
            elapsed += dt;
            worst = Math.max(worst, dt);
        }
        previous = start;
        lights = Math.max(lights, lightsDone - start);
        lod = Math.max(lod, end - lightsDone);
    }

    private int percentile(int percent) {
        long left = ((long)count * percent + 99) / 100;
        for (int i = 0; i < histogram.length; i++) if ((left -= histogram[i]) <= 0) return i;
        return 1000;
    }

    void appendAndRestart(StringBuilder out) {
        out.append("worldFrameIntervals=").append(count)
           .append("\nworldFramesPerSecond=").append(elapsed == 0 ? 0 : Math.round(count * 1e9 / elapsed))
           .append("\nframeP95MsCeilCapped1000=").append(percentile(95))
           .append("\nframeP99MsCeilCapped1000=").append(percentile(99))
           .append("\nframeMaxMs=").append(worst / 1e6)
           .append("\nframesAtLeast50ms=").append(stalls)
           .append("\nlightPrepareMaxMs=").append(lights / 1e6)
           .append("\nlodPrepareMaxMs=").append(lod / 1e6).append('\n');
        long last = previous;
        reset();
        previous = last;
    }

    void reset() {
        if (count > 0) java.util.Arrays.fill(histogram, 0);
        previous = elapsed = worst = lights = lod = 0;
        count = stalls = 0;
    }
}
