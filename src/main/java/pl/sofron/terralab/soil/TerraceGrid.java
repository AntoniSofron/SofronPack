package pl.sofron.terralab.soil;

final class TerraceGrid {
    static final int SIZE = 48;
    static final int BLOCKED = Integer.MIN_VALUE;
    static final int[] OFFSETS = {1, -1, SIZE, -SIZE};

    static int index(int x, int z) {
        return (z + 16) * SIZE + x + 16;
    }

    static boolean isStep(int[] h, int i) {
        return uphillOffset(h, i) != 0;
    }

    static int uphillOffset(int[] h, int i) {
        int low = h[i];
        if (low == BLOCKED) return 0;
        for (int d : OFFSETS) {
            if (h[i - d] == low && h[i + d] == low + 1 && h[i + 2 * d] == low + 1) return d;
        }
        return 0;
    }

    static boolean inBand(int[] h, boolean[] edge, int i) {
        if (!edge[i]) return false;
        for (int d : OFFSETS) {
            if (edge[i + d] && h[i + d] == h[i]) return true;
        }
        return false;
    }
}
