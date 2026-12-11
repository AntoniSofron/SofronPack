package pl.sofron.terralab.trees;

/** One reusable breadth-first search per mesh worker. Only real snow contributes height. */
public abstract class SnowPlantSearch {
    static final int FOLIAGE = -1;
    public static final int RADIUS = 3;
    private static final int WIDTH = RADIUS * 2 + 1;
    private static final int CENTER = RADIUS * WIDTH + RADIUS;
    private static final int[] SIDES = {-1, 1, -WIDTH, WIDTH};
    private final int[] queue = new int[WIDTH * WIDTH];
    private final int[] visited = new int[WIDTH * WIDTH];
    private int stamp;

    /** Return FOLIAGE for a traversable tuft, 1..8 for snow, otherwise zero. */
    protected abstract int sample(int dx, int dz);

    public record Cover(int layers, int steps) {}
    private static final Cover NONE = new Cover(0, 0);
    private static final Cover[][] COVERS = new Cover[9][RADIUS + 1];
    static {
        for (int h = 0; h <= 8; h++)
            for (int s = 0; s <= RADIUS; s++) COVERS[h][s] = new Cover(h, s);
    }

    /** Leaf endpoints are 8/8 and 1/8 white. Their midpoint is exactly 9/16. */
    public static int blend(int rgb, int steps) {
        if (steps != 2) return SnowLeafGradient.blend(rgb, steps == 3 ? 8 : steps);
        int r = ((rgb >>> 16 & 255) * 7 + 255 * 9 + 8) >> 4;
        int g = ((rgb >>> 8 & 255) * 7 + 255 * 9 + 8) >> 4;
        int b = ((rgb & 255) * 7 + 255 * 9 + 8) >> 4;
        return (rgb & 0xff000000) | r << 16 | g << 8 | b;
    }

    /** Existing shader weights for 33%, 17% and no extra whitening. */
    public static int filter(int steps) {
        return steps == 3 ? 4 : steps == 2 ? 2 : 0;
    }

    protected static Cover withoutLayers(Cover cover) {
        return COVERS[0][cover.steps()];
    }

    public Cover search(boolean tint) {
        if (++stamp == 0) {
            java.util.Arrays.fill(visited, 0);
            stamp = 1;
        }
        queue[0] = CENTER;
        visited[CENTER] = stamp;
        int head = 0, tail = 1;
        for (int distance = 1; head < tail && distance <= RADIUS; distance++) {
            int sum = 0, count = 0;
            for (int end = tail; head < end;) {
                int cell = queue[head++];
                for (int delta : SIDES) {
                    int next = cell + delta;
                    if (visited[next] == stamp) continue;
                    visited[next] = stamp;
                    int value = sample(next % WIDTH - RADIUS, next / WIDTH - RADIUS);
                    if (value > 0) {
                        if (distance > 1) return COVERS[0][RADIUS + 1 - distance];
                        sum += value;
                        count++;
                    } else if (tint && value == FOLIAGE && distance < RADIUS) {
                        queue[tail++] = next;
                    }
                }
            }
            if (count > 0) return COVERS[(sum + count / 2) / count][tint ? RADIUS : 0];
        }
        return NONE;
    }
}
