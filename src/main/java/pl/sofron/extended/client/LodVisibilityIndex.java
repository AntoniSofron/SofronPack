package pl.sofron.extended.client;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import org.joml.FrustumIntersection;

/** Render-thread spatial index. Each group covers 4x4 tiles (16x16 chunks).
 * A group can only reject tiles. The original per-tile tests still decide visibility. */
final class LodVisibilityIndex<T> {
    private final Long2ObjectOpenHashMap<Cell<T>> cells = new Long2ObjectOpenHashMap<>();
    private final java.util.ArrayList<Cell<T>> active = new java.util.ArrayList<>();

    static final class Cell<T> {
        final int x, z;
        private int index;
        private final Object[] tiles = new Object[16];
        private final float[] lows = new float[16], highs = new float[16];
        private float low, high;
        private int mask;

        Cell(int x, int z, int index) {
            this.x=x; this.z=z; this.index=index;
        }
        @SuppressWarnings("unchecked")
        T tile(int slot) { return (T)tiles[slot]; }

        private void set(int slot, T tile, float min, float max) {
            tiles[slot]=tile;
            lows[slot]=min;
            highs[slot]=max;
            if (tile == null) mask &= ~(1<<slot);
            else mask |= 1<<slot;
            low=Float.POSITIVE_INFINITY;
            high=Float.NEGATIVE_INFINITY;
            for (int bits=mask; bits!=0; bits &= bits-1) {
                int i=Integer.numberOfTrailingZeros(bits);
                low=Math.min(low,lows[i]);
                high=Math.max(high,highs[i]);
            }
        }

        int candidates(FrustumIntersection view, double cx, double cy, double cz) {
            // Round outward even across float exponent boundaries.
            float left=(float)(x*64.0-cx), top=(float)(z*64.0-cz);
            float right=(float)((x+3)*64.0-cx)+64f, bottom=(float)((z+3)*64.0-cz)+64f;
            return view.testAab(left,(float)(low-cy)-0.03125f,top,
                    right,(float)(high-cy)+0.03125f,bottom) ? mask : 0;
        }
    }

    int size() { return active.size(); }
    Cell<T> cell(int i) { return active.get(i); }
    void clear() { cells.clear(); active.clear(); }

    void set(long key, T tile, float low, float high) {
        int x=(int)(key>>32), z=(int)key;
        long group=key & 0xfffffffcfffffffcL;
        Cell<T> cell=cells.get(group);
        if (cell==null) {
            if (tile==null) return;
            cell=new Cell<>(x & ~3,z & ~3,active.size());
            cells.put(group,cell);
            active.add(cell);
        }
        cell.set((x&3) | ((z&3)<<2),tile,low,high);
        if (cell.mask==0) {
            cells.remove(group);
            Cell<T> tail=active.removeLast();
            if (tail!=cell) {
                active.set(cell.index,tail);
                tail.index=cell.index;
            }
        }
    }
}
