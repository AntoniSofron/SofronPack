package pl.sofron.terralab.trees;

/** One reusable breadth-first search per mesh worker. Only real snow contributes height. */
public abstract class SnowPlantSearch {
    static final int GRASS = -1;
    private static final int R = SnowLeafGradient.DEPTH;
    private static final int WIDTH = R * 2 + 1;
    private static final int CENTER = R * WIDTH + R;
    private static final int[] SIDES = {-1, 1, -WIDTH, WIDTH};
    private final int[] queue = new int[WIDTH * WIDTH];
    private final int[] visited = new int[WIDTH * WIDTH];
    private int stamp;

    /** Return GRASS for a traversable tuft, 1..8 for snow, otherwise zero. */
    protected abstract int sample(int dx, int dz);

    public record Cover(int layers, int steps) {}
    private static final Cover NONE = new Cover(0, 0);
    private static final Cover[][] COVERS = new Cover[9][R + 1];
    static {
        for (int h = 0; h <= 8; h++)
            for (int s = 0; s <= R; s++) COVERS[h][s] = new Cover(h, s);
    }

    public Cover search(boolean grass) {
        if (++stamp == 0) {
            java.util.Arrays.fill(visited, 0);
            stamp = 1;
        }
        queue[0] = CENTER;
        visited[CENTER] = stamp;
        int head = 0, tail = 1;
        for (int distance = 1; head < tail && distance <= R; distance++) {
            int sum = 0, count = 0;
            for (int end = tail; head < end;) {
                int cell = queue[head++];
                for (int delta : SIDES) {
                    int next = cell + delta;
                    if (visited[next] == stamp) continue;
                    visited[next] = stamp;
                    int value = sample(next % WIDTH - R, next / WIDTH - R);
                    if (value > 0) {
                        if (distance > 1) return COVERS[0][R + 1 - distance];
                        sum += value;
                        count++;
                    } else if (grass && value == GRASS && distance < R) {
                        queue[tail++] = next;
                    }
                }
            }
            if (count > 0) return COVERS[(sum + count / 2) / count][grass ? R : 0];
        }
        return NONE;
    }
}
