package pl.sofron.cycles;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static pl.sofron.cycles.CalendarRules.Effect.*;

class CalendarRulesTest {
    private final CalendarRules rules=new CalendarRules();
    @Test void dawnAndHours() {
        int[] days={1,39,43,51,60,61,121};
        String[] names={"甲子日","壬寅日","丙午日","甲寅日","癸亥日","甲子日","甲子日"};
        for (int i=0;i<days.length;i++)
            assertEquals(names[i],rules.calculate(days[i]-1,0).name());
        assertEquals(3,CalendarRules.hour(0));
        assertEquals(6,CalendarRules.hour(6000));
        assertEquals(9,CalendarRules.hour(12000));
        assertEquals(0,CalendarRules.hour(18000));
        assertEquals(11,CalendarRules.hour(16999));
        assertEquals(0,CalendarRules.hour(17000));
        assertEquals(3,CalendarRules.hour(-1));
    }

    @Test void allCombinations() {
        int[] counts=new int[5];
        for (int d=0;d<120;d++) {
            counts[rules.calculate(d,0).relation()]++;
            for (int h=0;h<12;h++) {
                var s=rules.calculate(d,h);
                assertEquals(d%2==0,s.yang());
                assertEquals(h==d%12?1.25:1,s.resonance());
                assertEquals(d%8,s.moon());
                if (d%4==2) assertEquals(1,s.lunar(),1e-12);
                assertArrayEquals(s.values(),new CalendarRules().calculate(d+120,h).values());
            }
        }
        assertArrayEquals(new int[]{24,24,24,24,24},counts);
        assertEquals(1.25,rules.calculate(0,3).base());
        assertEquals(.5,rules.calculate(1,3).base());
        assertEquals(.9,rules.calculate(0,8).time());
        assertEquals(1.15,rules.calculate(0,0).lunar());
        assertEquals(.85,rules.calculate(4,0).lunar());
    }

    @Test void tigerAndRat() {
        var s=rules.calculate(50,0);
        assertEquals(2.2,s.power(),1e-12);
        assertEquals(.44,s.get(PLANTS),1e-12);
        assertEquals(.44,s.get(OUTGOING),1e-12);
        assertEquals(.44,s.get(HUNGER),1e-12);
        assertEquals(.88,s.get(WOOD_SPAWN)+s.get(YANG_SPAWN),1e-12);
        assertEquals(0,s.get(MENDING));
        var fire=rules.calculate(3,2);
        assertEquals(0,fire.get(INCOMING)-fire.get(FIRE_DAMAGE));
        rules.scales.put(HUNGER,0.0);
        assertEquals(0,rules.calculate(50,0).get(HUNGER));
        rules.enabled=false;
        for (double v:rules.calculate(2,1).values()) assertEquals(0,v);
    }

    @Test void animalBonusesFollowDayAndHourOnce() {
        for (int d=0;d<120;d++) for (int h=0;h<12;h++) {
            var s=rules.calculate(d,h);
            for (var a:CalendarRules.Animal.values()) {
                double expected=a.ordinal()==d%12 || a.ordinal()==h ? .2*s.power() : 0;
                assertEquals(expected,s.animal(a),1e-12);
            }
        }
        rules.enabled=false;
        for (var a:CalendarRules.Animal.values()) assertEquals(0,rules.calculate(0,5).animal(a));
    }
}
