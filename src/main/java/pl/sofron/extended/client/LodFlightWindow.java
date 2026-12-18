package pl.sofron.extended.client;

import it.unimi.dsi.fastutil.longs.LongLinkedOpenHashSet;

/** Walk the changed strips of the three detail squares and the row
 * endpoints of both circular clipping tests. No world or GPU reads. */
final class LodFlightWindow {
    private final LongLinkedOpenHashSet changes = new LongLinkedOpenHashSet(1024);
    private static final int[] BORDERS = {40, 64, 96};

    int size() { return changes.size(); }
    void clear() { changes.clear(); }
    long poll() { return changes.removeFirstLong(); }

    void move(int ox, int oz, int x, int z, int radius, int handoff) {
        circle(ox, oz, x, z, handoff, true);
        for (int r : BORDERS) {
            if (r >= radius + 4) continue;
            // Shift X, then Z. A chunk crossing either edge changes the
            // packed detail of its owner even if the tile spans both sides.
            int lowX = Math.min(ox,x), highX = Math.max(ox,x);
            int lowZ = Math.min(oz,z), highZ = Math.max(oz,z);
            if (ox != x) {
                strip(lowX-r, highX-r-1, oz-r, oz+r);
                strip(lowX+r+1, highX+r, oz-r, oz+r);
            }
            if (oz != z) {
                strip(x-r, x+r, lowZ-r, highZ-r-1);
                strip(x-r, x+r, lowZ+r+1, highZ+r);
            }
        }
        circle(ox, oz, x, z, radius, false);
    }

    private void strip(int left, int right, int top, int bottom) {
        for (int row = top >> 2; row <= (bottom >> 2); row++)
            add(row, left >> 2, right >> 2);
    }

    private void add(int row, int first, int last) {
        for (int col = first; col <= last; col++)
            changes.add(((long)col << 32) | (row & 0xffffffffL));
    }

    private void circle(int ox, int oz, int x, int z, int r, boolean inner) {
        if (r <= 0) return;
        int first = (Math.min(oz,z)-r) >> 2;
        int last = (Math.max(oz,z)+r) >> 2;
        for (int row = first; row <= last; row++) {
            long before = range(ox, oz, row, r, inner);
            long after = range(x, z, row, r, inner);
            if (before == after) continue;
            int a = (int)(before >> 32), b = (int)before;
            int c = (int)(after >> 32), d = (int)after;
            if (a > d || c > b || a > b || c > d) {
                add(row, a, b);
                add(row, c, d);
            } else {
                add(row, Math.min(a,c), Math.max(a,c)-1);
                add(row, Math.min(b,d)+1, Math.max(b,d));
            }
        }
    }

    // Inclusive tile interval for this row. Inner test is strict, outer
    // includes the one-chunk guard and the renderer's square clipping box.
    private static long range(int x, int z, int row, int r, boolean inner) {
        int top = row * 4 - z;
        if (top > r || top + 3 < -r) return 1L << 32;
        int dz = inner ? Math.max(1-top, top+4) : Math.max(0, Math.abs(top+2)-3);
        int square = r*r - dz*dz - (inner ? 1 : 0);
        if (square < 0) return 1L << 32;
        int span = (int)Math.sqrt(square);
        int left = inner ? (x+4-span) >> 2 : Math.max(x-r,x-span-2) >> 2;
        int right = inner ? (x-4+span) >> 2 : Math.min(x+r,x+span+1) >> 2;
        return ((long)left << 32) | (right & 0xffffffffL);
    }
}
