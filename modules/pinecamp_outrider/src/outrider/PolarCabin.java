package outrider;

import com.antaurora.vettura.api.VetturaVehicle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import outrider.Furniture.Box;

/** IDs 3 through 5 retain the original vehicle layout numbering. */
final class PolarCabin {
    private PolarCabin(){}
    private static final ResourceLocation[] MODELS = {
        null,null,null,
        ResourceLocation.parse("outrider:ural"),ResourceLocation.parse("outrider:zetros"), ResourceLocation.parse("suntrail:man8"),
        ResourceLocation.parse("coastline:azure"), ResourceLocation.parse("coastline:sage")
    };
    private static final double[] FLOOR={0,0,0,1.408,1.408,1.408,.62,.62};
    private static final double[] FRONT={0,0,0,-.835,-.835,-.835,-2.48,-2.01};
    private static boolean outrider(int model){return model>=3 && model<MODELS.length;}
    static final double[] AISLE={.84,2.414,-.295,1.643};
    private static final Vec3[][] BEDS=new Vec3[MODELS.length][];
    private static final Box[] OUTRIDER=new Box[TwinFurniture.COUNT];
    static {
        for(int k=3;k<MODELS.length;k++){
            if(k>=6){
                BEDS[k]=new Vec3[]{new Vec3(-.756,1.236,.089),new Vec3(.756,1.236,.089)};
                continue;
            }
            Vec3[] beds=BEDS[k]=new Vec3[k==4 ? 2:4];
            for(int n=0;n<beds.length;n++)
                beds[n]=new Vec3((n%2==0?-.78:.78),FLOOR[k]+(n<2?.675:1.438),.848);
        }
        for(int k=0;k<3;k++){
            double z=.912+.71*k;
            OUTRIDER[k]=OUTRIDER[k+3]=new Box(-.463,-.372,.078,.405,z-.345,z+.345);
        }
        for(int k=0;k<2;k++){
            double z=.01+.35*k;
            OUTRIDER[6+k]=OUTRIDER[9+k]=new Box(-.541,-.449,.157,.616,z-.166,z+.166);
        }
        OUTRIDER[8]=OUTRIDER[11]=new Box(-.68,-.587,1.291,1.778,2.901,3.721);
    }
    static int id(ResourceLocation model){
        for(int i=3;i<MODELS.length;i++)if(MODELS[i].equals(model))return i;
        return -1;
    }
    static int id(VetturaVehicle v){return v==null?-1:id(v.model());}
    static Vec3[] beds(int index){return BEDS[index];}
    static double floor(int index){return FLOOR[index];}
    static boolean inside(int index,Vec3 p){
        double up=p.y-FLOOR[index];
        if(index>=6)return Math.abs(p.x)<=1.16 && up>=-.145 && up<=1.89 && p.z>=FRONT[index] && p.z<=(index==6?2.50:2.07);
        return Math.abs(p.x)<=1.193 && up>=-.145 && up<=1.89 && p.z>=FRONT[index] && p.z<=(outrider(index)?3.92:3.685);
    }
    static String label(int i) {
        if (i<6) return (i<3?"左铺储物抽屉 ":"右铺储物抽屉 ")+(1+i%3);
        if (i==8 || i==11) return i==8?"左后吊柜":"右后吊柜";
        return (i<8?"左操作台抽屉 ":"右操作台抽屉 ")+(1+i%3);
    }
    static String bedName(int n){
        return (n%2==0?"左侧":"右侧")+(n>=2?"上铺":"卧铺");
    }
    private static final Box[] COAST=new Box[6];
    private static final Box COAST_BED=new Box(-1.055,-.46,.432,.697,-.167,1.835);
    static {
        for(int i=0;i<3;i++){
            double z=.165+.67*i;
            COAST[i]=new Box(-.506,-.398,.052,.398,z-.324,z+.324);
            COAST[i+3]=new Box(-.792,-.688,1.68,1.987,z-.324,z+.324);
        }
    }
    private static int caravan(Vec3 a,Vec3 d,int mask){
        double y=a.y-.62;
        if(!Double.isFinite(a.x+y+a.z+d.lengthSqr()) || Math.abs(d.lengthSqr()-1)>.05 ||
                a.z<-.915 || a.z>2.36 || y<.25 || y>2.08 || (a.x<-.26 && a.z<-.285))return -1;
        double best=Furniture.REACH;
        int hit=-1;
        for(int side=0;side<2;side++){
            double sign=side==0?1:-1;
            double x=sign*a.x,u=sign*d.x;
            if(u>=0 || x<-.61)continue;
            for(int k=0;k<6;k++){
                int index=side*3+k%3+(k>=3?6:0);
                double slide=(mask&(1<<index))!=0?TwinFurniture.SLIDE:0;
                double t=COAST[k].hit(x,y,a.z,u,d.y,d.z,slide,true);
                if(t<best){best=t;hit=index;}
            }
            double t=COAST_BED.hit(x,y,a.z,u,d.y,d.z,0,false);
            if(t<best){best=t;hit=Furniture.REAR+side;}
        }
        return hit;
    }
    static int pick(int model,Vec3 a,Vec3 d,int mask){
        if(model>=6)return caravan(a,d,mask);
        double y=a.y-FLOOR[model];
        boolean range=outrider(model);
        Box[] pulls=OUTRIDER;
        if(!range || !Double.isFinite(a.x+y+a.z+d.lengthSqr()) || Math.abs(d.lengthSqr()-1)>.05 ||
           a.z<(range?-.835:-1.54) || a.z>(range?3.92:3.674) || y<.25 || y>2.04)return -1;
        double best=Furniture.REACH;
        int hit=-1;
        for(int side=0;side<2;side++){
            double sign=side==0?1:-1;
            double x=sign*a.x,u=sign*d.x;
            if(u>=0 || x<-.60) continue;
            for(int i=0;i<pulls.length;i++){
                if(TwinFurniture.left(i)!=(side==0))continue;
                if(i<6 && (a.z<.22 || a.z>3.018))continue;
                if((i==8 || i==11) && a.z<1.934)continue;
                if(i>=6 && i%3!=2 && (a.z<-.82 || a.z>(range?1.085:.785)))continue;
                double slide=(mask&(1<<i))!=0?TwinFurniture.SLIDE:0;
                double t=pulls[i].hit(x,y,a.z,u,d.y,d.z,slide,true);
                if(t<best){best=t;hit=i;}
            }
            if(a.z<.361 || a.z>2.874)continue;
            for(int n=0;n<BEDS[model].length/2;n++){
                double t=(n==0?LOW:HIGH).hit(x,y,a.z,u,d.y,d.z,0,false);
                if(t>=best) continue;
                best=t;hit=Furniture.REAR+side+2*n;
            }
        }
        return hit;
    }
    private static final Box LOW=new Box(-1.121,-.418,.434,.695,.551,2.737);
    private static final Box HIGH=new Box(-1.121,-.418,1.153,1.486,.551,2.737);
}
