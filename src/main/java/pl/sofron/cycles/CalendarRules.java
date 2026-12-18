package pl.sofron.cycles;

import java.util.EnumMap;

public final class CalendarRules {
    public boolean enabled = true, showInF3 = true;
    public double baseEffect = .20, sameElementMultiplier = 2, daySupportsAnimalMultiplier = 1.5,
            animalSupportsDayMultiplier = 1.25, animalControlsDayMultiplier = .75,
            dayControlsAnimalMultiplier = .5, hourSupportMultiplier = 1.1, hourConflictMultiplier = .9,
            animalResonanceMultiplier = 1.25, moonInfluence = .15, baseFortuneLevel = 2, baseMendingEfficiency = 2;

    public enum Animal { RAT, OX, TIGER, RABBIT, DRAGON, SNAKE, HORSE, GOAT, MONKEY, ROOSTER, DOG, PIG }

    public enum Effect {
        PLANTS, TREES, GRASS, MYCELIUM, WOOD_SPAWN, HEAL, HUNGER,
        FURNACE, CAMPFIRE, FIRE_DAMAGE, LAVA, SPREAD,
        KNOCKBACK, FALL, WALK, MENDING, DURABILITY, JUMP, FORTUNE,
        FISHING, SWIM, AIR, DROWNING, FREEZING,
        YIN_SPAWN, INCOMING, YANG_SPAWN, OUTGOING
    }
    public EnumMap<Effect,Double> scales = new EnumMap<>(Effect.class);
    public CalendarRules() {
        for (Effect e : Effect.values()) scales.put(e, 1.0);
    }

    public static final String STEMS = "甲乙丙丁戊己庚辛壬癸", BRANCHES = "子丑寅卯辰巳午未申酉戌亥";
    public static final int[] ELEMENT = {4,2,0,0,2,1,1,2,3,3,2,4};

    public record State(long day, int hour, int moon, int relation, double base, double time,
                        double resonance, double lunar, double power, double effect, boolean visible,
                        double[] values) {
        public int index() { return Math.floorMod(day,60); }
        public String name() { return "" + STEMS.charAt(index()%10) + BRANCHES.charAt(index()%12) + "日"; }
        public boolean yang() { return (day & 1) == 0; }
        public double animal(Animal sign) {
            // Resonance for matching signs is already included in power.
            return sign.ordinal()==hour || sign.ordinal()==index()%12 ? effect : 0;
        }
        public double get(Effect e) { return values[e.ordinal()]; }
    }
    public static int hour(long ticks) { return (Math.floorMod(ticks,24000)+7000)%24000/2000; }

    public State calculate(long day, int hour) {
        int animal = Math.floorMod(day,12), element = Math.floorMod(day,10)/2, moon = Math.floorMod(day,8);
        int relation = Math.floorMod(ELEMENT[animal]-element,5);
        double base = switch (relation) {
            case 0 -> sameElementMultiplier;
            case 1 -> daySupportsAnimalMultiplier;
            case 2 -> dayControlsAnimalMultiplier;
            case 3 -> animalControlsDayMultiplier;
            default -> animalSupportsDayMultiplier;
        };
        double time = switch (Math.floorMod(element-ELEMENT[hour],5)) {
            case 1 -> hourSupportMultiplier;
            case 2 -> hourConflictMultiplier;
            default -> 1;
        };
        boolean yang = (day & 1)==0;
        double resonance = animal == hour ? animalResonanceMultiplier : 1;
        double lunar = 1 + (yang ? 1 : -1)*moonInfluence*Math.cos(moon*Math.PI/4);
        double power = enabled ? base*time*resonance*lunar : 0;
        double[] values = new double[Effect.values().length];
        for (Effect e : Effect.values()) {
            int group = switch (e) {
                case PLANTS,TREES,GRASS,MYCELIUM,WOOD_SPAWN,HEAL,HUNGER -> 0;
                case FURNACE,CAMPFIRE,FIRE_DAMAGE,LAVA,SPREAD -> 1;
                case KNOCKBACK,FALL,WALK -> 2;
                case MENDING,DURABILITY,JUMP,FORTUNE -> 3;
                case FISHING,SWIM,AIR,DROWNING,FREEZING -> 4;
                case YIN_SPAWN,INCOMING -> yang ? -1 : element;
                case YANG_SPAWN,OUTGOING -> yang ? element : -1;
            };
            double rate = e == Effect.MENDING ? baseMendingEfficiency :
                    e == Effect.FORTUNE ? baseFortuneLevel : baseEffect;
            if (group == element) values[e.ordinal()] = rate*power*scales.getOrDefault(e,1.0);
        }
        return new State(day,hour,moon,relation,base,time,resonance,lunar,power,baseEffect*power,
                enabled && showInF3,values);
    }
}
