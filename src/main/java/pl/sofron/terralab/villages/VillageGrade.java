package pl.sofron.terralab.villages;

import java.util.ArrayList;
import java.util.List;
import java.util.function.IntBinaryOperator;

/** Heights are stored in half blocks relative to the plaza. Buildings need level pads,
 * while every adjacent pair of road cells must be walkable without jumping. */
final class VillageGrade {
    private record Pad(int x0, int z0, int x1, int z1, int level) {
        int distance(int x, int z, int endX, int endZ) {
            return Math.max(0, Math.max(Math.max(x0-endX, x-x1), Math.max(z0-endZ, z-z1)));
        }
    }
    private final List<Pad> pads = new ArrayList<>();
    private final IntBinaryOperator terrain;
    VillageGrade(IntBinaryOperator terrain) { this.terrain = terrain; }

    int addPad(int x, int z, int endX, int endZ) {
        int y = pads.isEmpty() ? 0 : terrain.applyAsInt((x+endX)>>1, (z+endZ)>>1);
        pads.add(new Pad(x,z,endX,endZ,y));
        return pads.size()-1;
    }

    private int[] levels;

    void resolve() {
        levels=pads.stream().mapToInt(Pad::level).toArray();
        // Close the height constraints across all pads before placing anything:
        // a long farm can connect two previously distant thresholds.
        for (int pass=0; pass<pads.size(); pass++) {
            boolean changed=false;
            for (int i=0; i<pads.size(); i++) for (int j=0; j<i; j++) {
                Pad a=pads.get(i), b=pads.get(j);
                int rise=Math.max(0,a.distance(b.x0,b.z0,b.x1,b.z1)-2)/2;
                int low=Math.min(levels[i],levels[j]);
                if (levels[i]>low+rise) { levels[i]=low+rise; changed=true; }
                if (levels[j]>low+rise) { levels[j]=low+rise; changed=true; }
            }
            if (!changed) break;
        }
        int plaza=levels[0];
        for (int i=0; i<levels.length; i++) levels[i]-=plaza;
    }

    int level(int pad) { return levels[pad]; }

    boolean occupied(int x, int z) {
        for (int i=0; i<pads.size(); i++)
            if (pads.get(i).distance(x,z,x,z)==0) return true;
        return false;
    }

    int[][] roadLevels(int minX, int minZ, int width, int depth) {
        int[][] h = new int[depth][width];
        // Clamp the terrain to the reachable height interval around every threshold.
        // Two distance-transform passes limit successive rises to a single half block.
        for (int z=0; z<depth; z++) for (int x=0; x<width; x++) {
            int px=x+minX, pz=z+minZ;
            int y=2*terrain.applyAsInt(px,pz);
            for (int i=0; i<pads.size(); i++) {
                int distance=Math.max(0,pads.get(i).distance(px,pz,px,pz)-1);
                y=Math.clamp(y, 2*levels[i]-distance, 2*levels[i]+distance);
            }
            h[z][x]=y;
        }
        for (int z=0; z<depth; z++) for (int x=0; x<width; x++) {
            if (z>0) h[z][x]=Math.min(h[z][x], h[z-1][x]+1);
            if (x>0) h[z][x]=Math.min(h[z][x], h[z][x-1]+1);
        }
        for (int z=depth-1; z>=0; z--) for (int x=width-1; x>=0; x--) {
            if (z+1<depth) h[z][x]=Math.min(h[z][x], h[z+1][x]+1);
            if (x+1<width) h[z][x]=Math.min(h[z][x], h[z][x+1]+1);
        }
        return h;
    }
}
