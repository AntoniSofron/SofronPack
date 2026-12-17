package pl.sofron.cycles;

import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static pl.sofron.cycles.CalendarRules.*;

public final class CycleHud implements ClientModInitializer {
    private static final String[] ELEMENTS = {"木 Wood","火 Fire","土 Earth","金 Metal","水 Water"};
    private static final int[] COLORS = {0xff65be80,0xffef685b,0xffd8ab50,0xffb3b6c0,0xff61a9e8};
    private static final String[] ANIMALS = {"鼠 Rat","牛 Ox","虎 Tiger","兔 Rabbit","龍 Dragon","蛇 Snake",
            "馬 Horse","羊 Goat","猴 Monkey","雞 Rooster","狗 Dog","豬 Pig"};
    private static final String[] MOONS = {"Full Moon","Waning Gibbous","Last Quarter","Waning Crescent",
            "New Moon","Waxing Crescent","First Quarter","Waxing Gibbous"};
    private static final String[] RELATIONS = {"Same element","Day supports animal","Day controls animal",
            "Animal controls day","Animal supports day"};
    private static final List<Line> lines = new ArrayList<>();
    private static State last;
    private static int minute = -1;
    private record Line(String text,int color) {}
    public void onInitializeClient() {
        ClientPlayNetworking.registerGlobalReceiver(Cycles.Sync.ID,(packet,ctx) -> Cycles.client=packet.state());
        ClientPlayConnectionEvents.DISCONNECT.register((handler,mc) -> Cycles.client=Cycles.off());
    }
    private static void add(String text,int color) { lines.add(new Line(text,color)); }
    private static void white(String fmt,Object... args) { add(String.format(Locale.ROOT,fmt,args),-1); }
    private static void update(State s,int m) {
        last=s;
        minute=m;
        lines.clear();
        int a=s.index()%12, e=s.index()%10/2, h=s.hour();
        white("[SOFRONPACK | 天時]");
        white("World %d  Cycle %d  Day %d/60",s.day()+1,Math.floorDiv(s.day(),60)+1,s.index()+1);
        add(s.name()+"  "+ELEMENTS[e],COLORS[e]);
        add(ANIMALS[a]+" ("+ELEMENTS[ELEMENT[a]]+")",COLORS[ELEMENT[a]]);
        add(s.yang()?"陽 Yang":"陰 Yin",s.yang()?-1:0xff666666);
        white("%02d:%02d  %c時",m/60,m%60,BRANCHES.charAt(h));
        add(ANIMALS[h]+" ("+ELEMENTS[ELEMENT[h]]+")",COLORS[ELEMENT[h]]);
        white("Moon %d/8  %s",s.moon()+1,MOONS[s.moon()]);
        white("%s x%.2f",RELATIONS[s.relation()],s.base());
        white("Hour x%.2f  Resonance x%.2f",s.time(),s.resonance());
        white("Moon x%.4f",s.lunar());
        white("Power %.2f%%  Effect %.2f%%",100*s.power(),100*s.effect());
    }
    public static void draw(GuiGraphicsExtractor g,Minecraft mc) {
        State s=Cycles.client;
        if (mc.level==null || !s.visible()) return;
        int m=(Math.floorMod(mc.level.getOverworldClockTime(),24000)+6000)%24000*60/1000;
        if (last!=s || m!=minute) update(s,m);
        int y=2+2*mc.font.lineHeight;
        for (var line:lines) {
            g.fill(1,y-1,mc.font.width(line.text)+4,y+mc.font.lineHeight-1,
                    line.color==0xff666666 ? 0xffeeeeee : 0xcf111111);
            g.text(mc.font,line.text,2,y,line.color,false);
            y+=mc.font.lineHeight;
        }
    }
}
