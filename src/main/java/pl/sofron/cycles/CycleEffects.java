package pl.sofron.cycles;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import static pl.sofron.cycles.CalendarRules.*;
import static pl.sofron.cycles.CalendarRules.Animal.*;
import static pl.sofron.cycles.CalendarRules.Effect.*;

/** Values from the synchronized state. A signed percentage is a modifier, an unsigned one a probability. */
final class CycleEffects {
    record Row(String label,String value,int color) {}
    private final List<Row> rows=new ArrayList<>();
    private final State state;
    private static final int TEXT=0xffe6edf2;
    static final String[] ELEMENTS={"木 Wood","火 Fire","土 Earth","金 Metal","水 Water"};
    static final int[] COLORS={0xff77db93,0xffff8275,0xffffcf73,0xffcfdaeb,0xff79beff};
    static final String[] ANIMALS={"鼠 Rat","牛 Ox","虎 Tiger","兔 Rabbit","龍 Dragon","蛇 Snake",
            "馬 Horse","羊 Goat","猴 Monkey","雞 Rooster","狗 Dog","豬 Pig"};

    private CycleEffects(State s) { state=s; }
    private void heading(String name,int color) { rows.add(new Row(name,"",color)); }
    private void row(String name,String value) { rows.add(new Row(name,value,TEXT)); }
    private static String fmt(String format,double value) { return String.format(Locale.ROOT,format,value); }
    private void change(String name,double v) { row(name,fmt("%+.2f%%",100*Math.max(-1,v))); }
    private void chance(String name,double v) { row(name,fmt("%.2f%%",100*Math.min(1,v))); }

    static List<Row> describe(State s) {
        var panel=new CycleEffects(s);
        int e=s.index()%10/2, d=s.index()%12, h=s.hour();
        for (Effect effect:Effect.values()) {
            double v=s.get(effect);
            if (v<=0) continue;
            if (effect==YIN_SPAWN || effect==INCOMING || effect==YANG_SPAWN || effect==OUTGOING) continue;
            if (panel.rows.isEmpty()) panel.heading("Element  "+ELEMENTS[e],COLORS[e]);
            panel.element(effect,v);
        }
        boolean first=true;
        for (var effect:new Effect[]{YIN_SPAWN,INCOMING,YANG_SPAWN,OUTGOING}) {
            if (s.get(effect)<=0) continue;
            if (first) panel.heading(s.yang()?"陽 Yang":"陰 Yin",s.yang()?0xffffdc89:0xffc7b9ff);
            first=false;
            panel.element(effect,s.get(effect));
        }
        panel.animal(d,d==h?"Day + hour":"Day");
        if (d!=h) panel.animal(h,"Hour");
        panel.totals();
        return List.copyOf(panel.rows);
    }

    private void element(Effect effect,double v) {
        switch (effect) {
            case PLANTS -> change("Crop growth",v);
            case TREES -> change("Sapling growth",v);
            case GRASS -> change("Grass spread",v);
            case MYCELIUM -> change("Mycelium spread",v);
            case WOOD_SPAWN,YANG_SPAWN -> change("Friendly spawn attempts",v);
            case HEAL -> change("Health recovery",v);
            case HUNGER -> change("Exhaustion",-v);
            case FURNACE -> change("Furnace speed",v);
            case CAMPFIRE -> change("Campfire speed",v);
            case FIRE_DAMAGE -> change("Fire damage taken",-v);
            case LAVA -> change("Lava flow speed",v);
            case SPREAD -> change("Fire spread speed",v);
            case KNOCKBACK -> change("Knockback taken",-v);
            case FALL -> change("Fall damage taken",-v);
            case WALK -> change("Walking speed",v);
            case MENDING -> row("Mending",fmt("%.2f HP/XP",v));
            case DURABILITY -> change("Durability loss",-v);
            case JUMP -> change("Jump height",v);
            case FORTUNE -> {
                double level=Math.min(64,v);
                int low=(int)level;
                row("Fortune (avg.)",fmt("Lv %.2f",level));
                if (level>low) chance("  Roll level "+(low+1),level-low);
            }
            case FISHING -> change("Bite speed",v);
            case SWIM -> change("Swim acceleration",v);
            case AIR -> chance("Save air",v);
            case DROWNING -> change("Drowning damage",-v);
            case FREEZING -> change("Freezing damage",-v);
            case YIN_SPAWN -> change("Hostile spawn attempts",v);
            case INCOMING -> change("Damage taken",v);
            case OUTGOING -> change("Damage vs mobs",v);
        }
    }

    private void animal(int index,String source) {
        var sign=Animal.values()[index];
        double v=state.animal(sign);
        if (v<=0) return;
        heading(source+"  "+ANIMALS[index]+"  ("+ELEMENTS[ELEMENT[index]]+")",COLORS[ELEMENT[index]]);
        switch (sign) {
            case RAT -> { chance("Double harvest",v); change("Apple drop chance",v); }
            case OX -> { change("Fire & fall damage",-v); change("Cow spawns",v); }
            case TIGER -> { change("Damage vs mobs",v); change("Cat & ocelot spawns",v); }
            case RABBIT -> { change("Jump height",v); change("Rabbit spawns",v); }
            case DRAGON -> { change("Damage from mobs",-v); change("Damage vs arthropods",v); }
            case SNAKE -> { chance("Double ore drops",v); change("Underwater vision",v); }
            case HORSE -> { change("Travel speed",v); change("Horse spawns",v); }
            case GOAT -> { change("Saturation duration",v); change("Goat spawns",v); }
            case MONKEY -> chance("Enchant +1 level",v);
            case ROOSTER -> { change("Egg laying rate",v); change("Chicken spawns",v); change("Mob loot",v); }
            case DOG -> { change("Wolf spawns",v); change("Taming chance",v); }
            case PIG -> { change("Pig spawns",v); chance("Diamond + emerald + Mending",v); }
        }
    }

    private void total(String label,double a,double b) {
        if (a==0 || b==0) return;
        if (rows.size()==beforeTotals) heading("Combined effects",0xff8fe7e1);
        change(label,a+b);
    }
    private int beforeTotals;
    private void totals() {
        beforeTotals=rows.size();
        var s=state;
        total("Friendly spawn attempts",s.get(WOOD_SPAWN),s.get(YANG_SPAWN));
        total("Jump height",s.get(JUMP),s.animal(RABBIT));
        total("Damage vs mobs",s.get(OUTGOING),s.animal(TIGER));
        total("Damage vs arthropods",s.get(OUTGOING)+s.animal(TIGER),s.animal(DRAGON));
        total("Damage from mobs",s.get(INCOMING),-s.animal(DRAGON));
        damage("Fire damage taken",s.get(FIRE_DAMAGE));
        damage("Fall damage taken",s.get(FALL));
        total("Drowning damage",s.get(INCOMING),-s.get(DROWNING));
        total("Freezing damage",s.get(INCOMING),-s.get(FREEZING));
        total("Walking speed",s.get(WALK),s.animal(HORSE)*(1+s.get(WALK)));
        if (s.get(HUNGER)>0 && s.animal(GOAT)>0)
            total("Exhaustion (saturated)",-s.get(HUNGER),-(1-s.get(HUNGER))*s.animal(GOAT)/(1+s.animal(GOAT)));
    }
    private void damage(String label,double resistance) {
        double incoming=state.get(INCOMING), ox=state.animal(OX);
        if (incoming>0) total(label,incoming,-resistance-ox);
        else total(label,-resistance,-ox);
    }
}
