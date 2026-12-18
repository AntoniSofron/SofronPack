package pl.sofron.cycles;

import java.util.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.*;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import static pl.sofron.cycles.CalendarRules.*;

import static pl.sofron.cycles.CycleEffects.*;

public final class CycleHud implements ClientModInitializer {
    private static List<Row> effects=List.of();
    private static int panelWidth;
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
        if (last!=s) effects=CycleEffects.describe(s);
        last=s;
        minute=m;
        lines.clear();
        int a=s.index()%12, e=s.index()%10/2, h=s.hour();
        white("[SOFRONPACK | 天時]");
        white("World %d  Cycle %d  Day %d/60",s.day()+1,Math.floorDiv(s.day(),60)+1,s.index()+1);
        add(s.name()+"  "+ELEMENTS[e]+(s.yang()?"  陽 Yang":"  陰 Yin"),COLORS[e]);
        add(ANIMALS[a]+" ("+ELEMENTS[ELEMENT[a]]+")",COLORS[ELEMENT[a]]);
        add(String.format(Locale.ROOT,"%02d:%02d  %c時  %s (%s)",m/60,m%60,BRANCHES.charAt(h),
                ANIMALS[h],ELEMENTS[ELEMENT[h]]),COLORS[ELEMENT[h]]);
        white("Moon %d/8  %s  x%.4f",s.moon()+1,MOONS[s.moon()],s.lunar());
        white("%s x%.2f",RELATIONS[s.relation()],s.base());
        white("Hour x%.2f  Resonance x%.2f",s.time(),s.resonance());
        white("Power %.2f%%  Effect %.2f%%",100*s.power(),100*s.effect());
    }
    public static void draw(GuiGraphicsExtractor g,Minecraft mc,int width,int height) {
        State s=Cycles.client;
        if (mc.level==null || !s.visible()) return;
        var font=mc.font;
        int m=(Math.floorMod(mc.level.getOverworldClockTime(),24000)+6000)%24000*60/1000;
        if (last!=s || m!=minute) {
            update(s,m);
            panelWidth=0;
            for (var line:lines) panelWidth=Math.max(panelWidth,font.width(line.text)+8);
            for (var row:effects)
                panelWidth=Math.max(panelWidth,font.width(row.label())+font.width(row.value())+16);
        }
        int step=font.lineHeight+1, top=font.lineHeight+6;
        int full=(lines.size()+effects.size())*step+4;
        // Keep a single readable column whenever possible. On short, wide screens
        // put the effects next to the calendar, leaving space for the right F3 panel.
        boolean split=full>height-top-4 && width>=2*panelWidth+8;
        int needed=split ? Math.max(lines.size(),effects.size())*step+4 : full;
        float scale=Math.min(1f,Math.min((height-top-4f)/needed,(width-4f)/panelWidth));
        if (scale<=0) return;
        g.pose().pushMatrix();
        try {
            g.pose().translate(2f,(float)top);
            g.pose().scale(scale,scale);
            int y=0;
            for (var line:lines) {
                g.fill(0,y,panelWidth,y+step,0xcd10151b);
                g.text(font,line.text,4,y+1,line.color,false);
                y+=step;
            }
            int x=split ? panelWidth+4 : 0;
            y=split ? 0 : y+2;
            for (var row:effects) {
                boolean header=row.value().isEmpty();
                g.fill(x,y,x+panelWidth,y+step,header?0xf0223040:0xd010151b);
                if (header) g.fill(x,y,x+2,y+step,row.color());
                g.text(font,row.label(),x+4,y+1,row.color(),false);
                if (!header) g.text(font,row.value(),x+panelWidth-4-font.width(row.value()),y+1,0xffffffff,false);
                y+=step;
            }
        } finally {
            g.pose().popMatrix();
        }
    }
}
