package pl.sofron.extended.client;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import org.junit.jupiter.api.Test;
import pl.sofron.extended.ExtendedLodLevels;
import static org.junit.jupiter.api.Assertions.*;

class LodFlightWindowTest {
    // Independent exhaustive reference, including all 16 chunks in a tile.
    private static long state(int tx,int tz,int x,int z,int r,int h) {
        int a=tx*4-x, b=tz*4-z;
        int dx=Math.max(0,Math.abs(a+2)-3), dz=Math.max(0,Math.abs(b+2)-3);
        if (a>r || b>r || a+3 < -r || b+3 < -r || dx*dx+dz*dz>r*r) return -1;
        int fx=Math.max(Math.abs(a-1),Math.abs(a+4)), fz=Math.max(Math.abs(b-1),Math.abs(b+4));
        if (fx*fx+fz*fz<h*h) return -2;
        long detail=0;
        for (int j=0;j<4;j++) for(int i=0;i<4;i++)
            detail=(detail<<2)|ExtendedLodLevels.ringForChunk(tx*4+i,tz*4+j,x,z);
        return detail;
    }

    @Test void movementMatchesFullScan() {
        var window=new LodFlightWindow();
        var changed=new LongOpenHashSet();
        var random=new java.util.Random(169);
        for (int k=0;k<1200;k++) {
            int x=random.nextInt(-5000,5000), z=random.nextInt(-5000,5000);
            int nx=x+random.nextInt(-4,5), nz=z+random.nextInt(-4,5);
            int radius=k%2==0?128:4*random.nextInt(1,33);
            int handoff=random.nextInt(0,61);
            window.move(x,z,nx,nz,radius,handoff);
            changed.clear();
            while(window.size()>0) assertTrue(changed.add(window.poll()));
            for(int tx=(x-radius-4)>>2;tx<=(x+radius+4)>>2;tx++)
                for(int tz=(z-radius-4)>>2;tz<=(z+radius+4)>>2;tz++) {
                    if(state(tx,tz,x,z,radius,handoff)==state(tx,tz,nx,nz,radius,handoff)) continue;
                    if(!changed.contains(((long)tx<<32)|(tz&0xffffffffL)))
                        fail("Missing "+tx+","+tz+" for move "+x+","+z+" -> "+nx+","+nz+" radius "+radius+" near "+handoff);
                }
        }
    }

    @Test void quickReversalsCoalesceBeforeConsumption() {
        var w=new LodFlightWindow();
        w.move(-1,0,0,0,128,10);
        int n=w.size();
        assertTrue(n>0 && n<600);
        for(int i=0;i<100;i++) {
            w.move(0,0,-1,0,128,10);
            w.move(-1,0,0,0,128,10);
        }
        assertEquals(n,w.size());
        w.clear();
        assertEquals(0,w.size());
    }

    @Test void straightAndDiagonalMovementVisitOnlyChangedStrips() {
        var w = new LodFlightWindow();
        for (int dz=0;dz<=1;dz++) {
            int total=0;
            for (int x=-8;x<8;x++) for (int z=-8;z<8;z++) {
                w.move(x,z,x+1,z+dz,128,10);
                total+=w.size();
                w.clear();
            }
            System.out.println("LOD window 1,"+dz+" mean tiles "+total/256.0);
            assertTrue(total < 256*(dz==0 ? 300 : 550));
        }
    }
}
