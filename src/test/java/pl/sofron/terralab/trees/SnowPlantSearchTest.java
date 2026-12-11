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
        assertEquals(new Cover(1, 8), search.search(true));
        grid[8][7] = 4;
        assertEquals(new Cover(3, 0), search.search(false));
        grid[9][8] = 2;
        grid[7][8] = 8;
        assertEquals(new Cover(4, 8), search.search(true));
    }

    @Test void grassFollowsTurnsAndStopsAtGaps() {
        grid[9][8] = GRASS;
        grid[9][9] = GRASS;
        grid[10][9] = 3;
        assertEquals(new Cover(0, 6), search.search(true));
        assertEquals(new Cover(0, 0), search.search(false));
        grid[9][8] = 0;
        assertEquals(new Cover(0, 0), search.search(true));
    }

    @Test void nearestSourceWinsAndDepthIsBounded() {
        for (int[] row : grid) java.util.Arrays.fill(row, GRASS);
        grid[16][9] = 8;
        assertEquals(new Cover(0, 0), search.search(true));
        for (int i = 8; i >= 2; i--) {
            grid[8][8 - i] = 1;
            assertEquals(new Cover(0, 9 - i), search.search(true));
        }
    }
}
