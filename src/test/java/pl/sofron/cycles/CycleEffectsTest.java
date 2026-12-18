package pl.sofron.cycles;

import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static pl.sofron.cycles.CalendarRules.Effect.*;

class CycleEffectsTest {
    private final CalendarRules rules=new CalendarRules();
    private static String last(List<CycleEffects.Row> rows,String key) {
        return rows.stream().filter(r->r.label().equals(key)).reduce((a,b)->b).orElseThrow().value();
    }

    @Test void allPhases() {
        int[] counts={2,2,2,2,2,2,2,2,1,3,2,2};
        for (int d=0;d<120;d++) for (int h=0;h<12;h++) {
            var s=rules.calculate(d,h);
            var rows=CycleEffects.describe(s);
            int day=d%12;
            int expected=counts[day]+(day==h?0:counts[h]);
            for (var v:s.values()) if (v>0) expected++;
            if (s.get(FORTUNE)%1>0) expected++;
            assertEquals(expected,rows.stream().takeWhile(r->!r.label().equals("Combined effects"))
                    .filter(r->!r.value().isEmpty()).count());
            assertEquals(day==h,rows.stream().anyMatch(r->r.label().startsWith("Day + hour")));
            assertTrue(rows.stream().anyMatch(r->r.label().contains(CycleEffects.ANIMALS[s.hour()])));
            assertTrue(rows.stream().anyMatch(r->r.label().contains(CycleEffects.ANIMALS[day])));
        }
    }

    @Test void realRatesAndTotals() {
        var rows=CycleEffects.describe(rules.calculate(50,0));
        assertEquals("+44.00%",last(rows,"Crop growth"));
        assertEquals("-44.00%",last(rows,"Exhaustion"));
        assertEquals("44.00%",last(rows,"Double harvest"));
        assertEquals("+88.00%",last(rows,"Friendly spawn attempts"));
        assertEquals("+88.00%",last(rows,"Damage vs mobs"));
        assertEquals("+0.00%",last(CycleEffects.describe(rules.calculate(3,2)),"Fire damage taken"));
    }

    @Test void configuredValuesAndCaps() {
        rules.scales.put(PLANTS,.5);
        rules.scales.put(TREES,0.0);
        rules.scales.put(HUNGER,10.0);
        var rows=CycleEffects.describe(rules.calculate(50,0));
        assertEquals("+22.00%",last(rows,"Crop growth"));
        assertFalse(rows.stream().anyMatch(r->r.label().equals("Sapling growth")));
        assertEquals("-100.00%",last(rows,"Exhaustion"));
        rules.baseEffect=2;
        assertEquals("100.00%",last(CycleEffects.describe(rules.calculate(50,5)),"Double ore drops"));
        rules.enabled=false;
        assertTrue(CycleEffects.describe(rules.calculate(0,0)).isEmpty());
    }

    @Test void metalShowsUnitsAndRoll() {
        rules.moonInfluence=0;
        rules.sameElementMultiplier=1;
        rules.hourConflictMultiplier=rules.hourSupportMultiplier=1;
        rules.baseFortuneLevel=2.25;
        var rows=CycleEffects.describe(rules.calculate(56,3));
        assertEquals("2.00 HP/XP",last(rows,"Mending"));
        assertEquals("Lv 2.25",last(rows,"Fortune (avg.)"));
        assertEquals("25.00%",last(rows,"  Roll level 3"));
        assertEquals("+40.00%",last(rows,"Jump height"));
    }
}
