package pl.sofron.terralab.trees;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static pl.sofron.terralab.trees.SnowPlantSearch.*;

class SnowPlantSearchTest {
    private final int[][] grid = new int[17][17];
    private final SnowPlantSearch search = new SnowPlantSearch() {
        protected int sample(int dx, int dz) { return grid[8 + dx][8 + dz]; }
    };

    @Test void averageOnlyRealSideLayers() {
        grid[9][9] = 8;
        assertEquals(new Cover(0, 0), search.search(true));
        grid[8][9] = 1;
        assertEquals(new Cover(1, 3), search.search(true));
        grid[8][7] = 4;
        assertEquals(new Cover(3, 0), search.search(false));
        grid[9][8] = 2;
        grid[7][8] = 8;
        assertEquals(new Cover(4, 3), search.search(true));
    }

    @Test void grassFollowsTurnsAndStopsAtGaps() {
        grid[9][8] = FOLIAGE;
        grid[9][9] = FOLIAGE;
        grid[10][9] = 3;
        assertEquals(new Cover(0, 1), search.search(true));
        assertEquals(new Cover(0, 0), search.search(false));
        grid[9][8] = 0;
        assertEquals(new Cover(0, 0), search.search(true));
    }

    @Test void nearestSourceWinsAndDepthIsBounded() {
        for (int[] row : grid) java.util.Arrays.fill(row, FOLIAGE);
        grid[12][8] = 8;
        assertEquals(new Cover(0, 0), search.search(true));
        for (int i = 3; i >= 2; i--) {
            grid[8][8 - i] = 1;
            assertEquals(new Cover(0, 4 - i), search.search(true));
        }
    }

    @Test void matchesLeafEndpointsAndExactMidpoint() {
        int base = 0xff003060;
        assertEquals(SnowLeafGradient.blend(base, 8), blend(base, 3));
        assertEquals(0xff8fa4b9, blend(base, 2));
        assertEquals(SnowLeafGradient.blend(base, 1), blend(base, 1));
        assertEquals(base, blend(base, 0));
        assertEquals(new Cover(0, 3), withoutLayers(new Cover(4, 3)));
        assertEquals(4, filter(3));
        assertEquals(2, filter(2));
        assertEquals(0, filter(1));
    }
}
