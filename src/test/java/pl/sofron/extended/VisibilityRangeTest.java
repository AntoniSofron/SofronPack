package pl.sofron.extended;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class VisibilityRangeTest {
    @Test void prepareBeforeFogOpensAndKeepVisibleTilesDuringContraction() {
        var range = new VisibilityRange();
        range.advance(32, 0);
        float visible = range.advance(128, 1d / 60);
        assertTrue(visible < 36);
        VisibilityRange.publish(visible, 128);
        assertEquals(128, VisibilityRange.preparationChunks());
        VisibilityRange.publish(63, 16);
        assertEquals(68, VisibilityRange.preparationChunks());
        VisibilityRange.publish(16, 16);
        assertEquals(20, VisibilityRange.preparationChunks());
        VisibilityRange.publish(16, 48);
        assertEquals(52, VisibilityRange.preparationChunks());
    }

    @Test void allHoursAndWeather() {
        int[] clear = {48,64,128,64,48,32,32,32};
        for (int tick = -24000; tick < 48000; tick += 1000) {
            float normal = clear[Math.floorMod(tick, 24000) / 3000];
            assertEquals(normal, VisibilityRange.target(tick,0,0,true));
            assertEquals(normal / 2, VisibilityRange.target(tick,1,0,false));
            assertEquals(normal / 4, VisibilityRange.target(tick,1,0,true));
            assertEquals(normal / 4, VisibilityRange.target(tick,1,1,false));
            assertEquals(normal / 8, VisibilityRange.target(tick,1,1,true));
        }
    }

    @Test void bothFogLayersReachTheSameHorizonEvenAtFourChunks() {
        for (int end : new int[]{4,6,8,12,16,24,32,48,64,128}) {
            double far = ExtendedLodFog.profileDistance(end,end);
            assertEquals(1f, ExtendedLodFog.regularOpacity(far));
            assertEquals(1f, ExtendedLodFog.opacity(far,1f,70));
            double near = ExtendedLodFog.profileDistance(2,end);
            assertEquals(0f, ExtendedLodFog.combinedOpacity(near,1f,70));
            double inside = ExtendedLodFog.profileDistance(end - .25,end);
            assertTrue(ExtendedLodFog.regularOpacity(inside) < 1f);
            assertTrue(ExtendedLodFog.opacity(inside,1f,70) < 1f);
        }
    }

    @Test void undergroundRestoresPreviousHorizonWithoutHeightSteps() {
        for (float surface : new float[]{4,16,32,48,64,128}) {
            assertEquals(surface, VisibilityRange.atHeight(surface, 140));
            assertEquals(surface, VisibilityRange.atHeight(surface, 60));
            assertEquals((128 + surface) / 2, VisibilityRange.atHeight(surface, 30));
            assertEquals(128f, VisibilityRange.atHeight(surface, 0));
            assertEquals(128f, VisibilityRange.atHeight(surface, -64));
        }
        double previous = 0;
        for (int i = 0; i <= 600; i++) {
            double weight = VisibilityRange.surfaceWeight(i / 10.0);
            assertTrue(weight >= previous && weight - previous < .003);
            previous = weight;
        }
    }

    @Test void transitionIsContinuousAcrossReversalsAndFrameRates() {
        var a = new VisibilityRange();
        var b = new VisibilityRange();
        a.advance(128,0);
        b.advance(128,0);
        for (int i=0; i<30; i++) a.advance(4,1d/30);
        for (int i=0; i<144; i++) b.advance(4,1d/144);
        float halfway = a.advance(4,0);
        assertEquals(halfway,b.advance(4,0),.0001);
        assertTrue(halfway > 4 && halfway < 128);
        assertTrue(a.advance(128,.01) > halfway);
        assertEquals(4, a.advance(4,20));
    }
}
