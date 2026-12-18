package pl.sofron.extended.client;

import org.joml.FrustumIntersection;
import org.joml.Matrix4f;
import java.util.Random;
import java.util.HashMap;
import static org.junit.jupiter.api.Assertions.*;
import org.junit.jupiter.api.Test;

class LodVisibilityIndexTest {
    record Tile(int x, int z, float low, float high) {
        long key() { return ((long)x<<32) | (z&0xffffffffL); }
    }

    @Test void replacementAndRetirementAcrossNegativeCoordinates() {
        var index=new LodVisibilityIndex<String>();
        index.set(-1L,"old",0,10);
        index.set(0,"other",0,10);
        index.set(-1L,"new",30,90);
        assertEquals(2,index.size());
        assertEquals("new",index.cell(0).tile(15));
        index.set(-1L,null,0,0);
        assertEquals("other",index.cell(0).tile(0));
        index.set(0,null,0,0);
        assertEquals(0,index.size());
        index.set(0,"world",0,10);
        index.clear();
        assertEquals(0,index.size());
    }

    @Test void flightMatchesFullScanAtEveryFrame() {
        var index=new LodVisibilityIndex<Tile>();
        var tiles=new HashMap<Long,Tile>();
        var random=new Random(171);
        long full=0, tests=0;
        for (int step=0;step<180;step++) {
            double cx=step*6.25-540, cy=160+Math.sin(step*.12)*210, cz=380-step*4.5;
            int centerX=(int)Math.floor(cx/64),centerZ=(int)Math.floor(cz/64);
            tiles.values().removeIf(t->{
                if (Math.abs(t.x-centerX)<=32 && Math.abs(t.z-centerZ)<=32) return false;
                index.set(t.key(),null,0,0);
                return true;
            });
            for(int x=centerX-32;x<=centerX+32;x++) for(int z=centerZ-32;z<=centerZ+32;z++){
                long key=((long)x<<32)|(z&0xffffffffL);
                if (tiles.containsKey(key) && random.nextInt(512)!=0) continue;
                Tile t=new Tile(x,z,random.nextInt(128)-64,64+random.nextInt(256));
                tiles.put(key,t);
                index.set(key,t,t.low,t.high);
            }
            var view=new FrustumIntersection(new Matrix4f().perspective(1.3f,1.77f,.025f,2560f)
                    .rotateX((float)Math.sin(step*.06)).rotateY(step*.13f),false);
            var expected=new java.util.HashSet<Long>();
            for(var t:tiles.values()){
                float x=(float)(t.x*64.0-cx),z=(float)(t.z*64.0-cz);
                if(view.testAab(x,(float)(t.low-cy)-.03125f,z,x+64,(float)(t.high-cy)+.03125f,z+64))
                    expected.add(t.key());
            }
            full+=tiles.size();
            tests+=index.size();
            for(int i=0;i<index.size();i++){
                var cell=index.cell(i);
                int mask=cell.candidates(view,cx,cy,cz);
                tests+=Integer.bitCount(mask);
                for(;mask!=0;mask&=mask-1){
                    int slot=Integer.numberOfTrailingZeros(mask);
                    Tile t=cell.tile(slot);
                    assertSame(tiles.get(t.key()),t);
                    assertEquals(t.x,cell.x+(slot&3));
                    assertEquals(t.z,cell.z+(slot>>2));
                    expected.remove(t.key());
                }
            }
            assertTrue(expected.isEmpty(),"Missed visible tiles at frame "+step);
        }
        assertTrue(tests < full);
        System.out.println("LOD flight bounds tests: "+full+" -> "+tests);
    }
}
