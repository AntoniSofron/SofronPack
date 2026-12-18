package pl.sofron.extended;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class LodTravelTest {
    @Test void travelPressureDoesNotDependOnFrameRateOrDirection() {
        for(int fps : new int[]{10,20,30,60,144,240,500}) {
            var travel = new LodTravel();
            for(int i=0;i<fps*2;i++) {
                double t=(double)i/fps;
                assertFalse(travel.moving(-4*t,-5*t,(long)(t*1e9)));
            }
            travel.reset();
            for(int i=0;i<fps*2;i++) {
                double t=(double)i/fps;
                boolean moving=travel.moving(21*t,-19*t,(long)(t*1e9));
                if(t>0.15) assertTrue(moving);
            }
            assertFalse(travel.moving(42,-38,3_100_000_000L));
            travel.reset();
            assertFalse(travel.moving(2000000,0,3_200_000_000L));
        }
    }

    @Test void encodingScratchIsPrivateAndNeverAliasedBySavedVoxel() {
        var cells=ExtendedVoxelStore.scratchCells(384*256);
        cells[12]=1;
        var voxel=ExtendedVoxelStore.encode(1,2,-64,384,new String[]{"minecraft:air","minecraft:stone"},cells);
        var next=ExtendedVoxelStore.scratchCells(384*256);
        assertSame(cells,next);
        next[12]=0;
        assertEquals(1,voxel.unpack()[12]);
        assertEquals(128*256,ExtendedVoxelStore.scratchCells(128*256).length);
    }
}
