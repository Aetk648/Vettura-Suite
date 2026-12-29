package pinecamp;

import net.minecraft.world.phys.Vec3;
import pinecamp.Furniture.Box;

/** Cabin coordinates are local to the truck. Right-hand drawers use the mirrored pick ray. */
final class TwinFurniture {
    private TwinFurniture(){}
    static final int COUNT=12;
    static final double SLIDE=.235;
    private static final Box[] PULLS=new Box[COUNT];
    private static final Box DAY=new Box(-1.00,-.365,1.117,1.42,.267,2.481);
    private static final Box LOFT=new Box(-1.014,1.014,2.303,2.53,-1.33,.247);
    private static final Box FRIDGE=new Box(.45,1.015,.69,2.231,1.797,2.59);
    private static final Box COUNTER=new Box(.436,1.021,1.504,1.590,.241,1.795);
    static {
        for(int k=0;k<3;k++){
            double z=.289+.721*k;
            PULLS[k]=new Box(-.441,-.357,.74,1.092,z-.004,z+.697);
            z=.268+.499*k;
            PULLS[k+3]=new Box(-.521,-.437,.752,1.479,z-.005,z+.477);
            z=.266+.790*k;
            PULLS[k+6]=PULLS[k+9]=new Box(-.739,-.655,2.543,2.83,z-.006,z+.765);
        }
    }
    static boolean left(int i){return i<3 || (i>=6 && i<=8);}
    static String name(int i){
        String group=i<3?"卧榻抽屉":i<6?"厨房抽屉":i<9?"左侧吊柜":"右侧吊柜";
        return group+" "+(i%3+1);
    }
    static int pick(Vec3 a,Vec3 b,int mask) {
        double x=a.x,y=a.y,z=a.z,u=b.x,v=b.y,w=b.z;
        if(!Double.isFinite(x+y+z+u+v+w) || Math.abs(b.lengthSqr()-1)>.05
                || z<.155 || z>2.73 || y<.85 || y>2.9)return -1;
        int hit=-1;
        double d=Furniture.REACH;
        for(int i=0;i<COUNT;i++){
            double sign=left(i)?1:-1;
            if(sign*u>=0 || sign*x<=PULLS[i].x0()) continue;
            double slide=(mask&(1<<i))==0?0:SLIDE;
            double t=PULLS[i].hit(sign*x,y,z,sign*u,v,w,slide,true);
            if(t<d){d=t;hit=i;}
        }
        if(v<0 && u<0){
            double t=DAY.hit(x,y,z,u,v,w,0,false);
            if(t<d){d=t;hit=Furniture.REAR;}
        }
        if(v>0 && w<0){
            double t=LOFT.hit(x,y,z,u,v,w,0,false);
            if(t<d){d=t;hit=Furniture.LOFT;}
        }
        if(hit<0 || FRIDGE.hit(x,y,z,u,v,w,0,false)<d || COUNTER.hit(x,y,z,u,v,w,0,false)<d)return -1;
        return hit;
    }
}
