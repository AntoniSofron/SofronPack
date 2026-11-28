package pl.sofron.terralab.villages;

import java.util.ArrayList;
import java.util.Random;

public class VillageGradeCheck {
    public static void main(String[] args) {
        Random random = new Random(113);
        int[][] lots = {{-7,-7,7,7}, {-8,-39,12,-13}, {33,-2,37,2}, {-18,-18,-12,-12},
                {-20,11,-12,19}, {-17,-10,-13,-4}, {-7,13,-1,20}, {2,13,9,19},
                {13,4,17,10}, {18,4,26,19}, {18,-19,26,-4}, {28,-19,36,-4}};
        int steppedLayouts=0;
        for (int layout=0; layout<240; layout++) {
            int dx=random.nextInt(-4,5), dz=random.nextInt(-4,5);
            var grade=new VillageGrade((x,z) -> Math.clamp(Math.floorDiv(dx*x+dz*z,20),-4,4));
            var selected=new ArrayList<int[]>();
            for (int i=0; i<lots.length; i++) {
                if (i>=3 && random.nextBoolean()) continue;
                int[] p=lots[i];
                grade.addPad(p[0],p[1],p[2],p[3]);
                selected.add(p);
            }
            grade.resolve();
            if (grade.level(0)!=0) throw new AssertionError("Plaza moved");
            int[][] h=grade.roadLevels(-24,-42,66,68);
            for (int i=0; i<selected.size(); i++) {
                int[] p=selected.get(i);
                for (int z=p[1]-1; z<=p[3]+1; z++) for (int x=p[0]-1; x<=p[2]+1; x++)
                    if (h[z+42][x+24]!=2*grade.level(i)) throw new AssertionError("Uneven threshold");
            }
            for (int z=1; z<h.length; z++) for (int x=1; x<h[z].length; x++)
                if (Math.abs(h[z][x]-h[z-1][x])>1 || Math.abs(h[z][x]-h[z][x-1])>1)
                    throw new AssertionError("Road requires jumping");
            for (int x=8; x<=32; x++) {
                if ((h[42][24+x]&1)!=0) { steppedLayouts++; break; }
            }
        }
        if (steppedLayouts<100) throw new AssertionError("Road collapsed to one level");
        System.out.println("PASS: 240 terrain layouts, "+steppedLayouts+" with half steps on the road to the well");
    }
}
