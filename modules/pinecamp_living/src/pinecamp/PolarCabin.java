package pinecamp;

import com.antaurora.vettura.api.VetturaVehicle;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import pinecamp.Furniture.Box;

/** Coordinates relative to each raised expedition floor. */
final class PolarCabin {
    private PolarCabin(){}
    private static final ResourceLocation[] MODELS = {
        ResourceLocation.parse("polarway:burlak"),ResourceLocation.parse("polarway:rusak"),
        ResourceLocation.parse("polarway:taiga"),ResourceLocation.parse("southpole:kharkov2")
    };
    static final int KHARKOV=3;
    private static final double[] FLOOR={1.53,1.307,1.084,1.33};
    private static final double[] FRONT={-2.88,-2.737,-3.067,-1.86};
    private static final double[] AISLE={.84,2.414,-.295,1.643};
    private static final double[] KH_AISLE={-1.32,-.54,.24,1.02};
    private static final Vec3[][] BEDS=new Vec3[MODELS.length][];
    private static final Box[] PULLS=new Box[12];
    private static final Box[] KH_PULLS=new Box[Furniture.DRAWERS];
    private static final Box KH_LOW=new Box(-1.42,-.51,.448,.648,-1.82,.44);
    private static final Box KH_HIGH=new Box(-1.42,-.51,1.376,1.615,-1.82,.44);
    static {
        for(int k=0;k<3;k++){
            Vec3[] beds=BEDS[k]=new Vec3[k==0?4:2];
            for(int n=0;n<beds.length;n++)
                beds[n]=new Vec3((n%2==0?-.78:.78),FLOOR[k]+(n<2?.675:1.438),.848);
            double z=.912+.71*k;
            PULLS[k]=PULLS[k+3]=new Box(-.463,-.372,.078,.405,z-.345,z+.345);
        }
        for(int k=0;k<2;k++){
            double z=-.238+.492*k;
            PULLS[6+k]=PULLS[9+k]=new Box(-.541,-.449,.157,.616,z-.23,z+.23);
        }
        PULLS[8]=PULLS[11]=new Box(-.68,-.587,1.291,1.778,2.86,3.511);
        BEDS[KHARKOV]=new Vec3[4];
        for(int n=0;n<4;n++)
            BEDS[KHARKOV][n]=new Vec3(n%2==0?-.945:.945,FLOOR[KHARKOV]+(n<2?.678:1.647),-1.497);
        // The four upper cabinets are ordered in left/right pairs. Lower
        // drawers are three consecutive faces on each side of the aisle.
        for(int i=0;i<3;i++){
            double bed=-1.405+.735*i,desk=2.22+.79*i;
            KH_PULLS[i]=KH_PULLS[i+3]=new Box(-.563,-.443,.094,.428,bed-.356,bed+.356);
            KH_PULLS[i+6]=KH_PULLS[i+9]=new Box(-.652,-.533,.182,.727,desk-.383,desk+.383);
        }
        KH_PULLS[12]=KH_PULLS[13]=new Box(-.723,-.602,1.58,2.124,3.431,4.169);
        KH_PULLS[14]=KH_PULLS[15]=new Box(-.723,-.602,1.58,2.124,4.271,5.009);
    }
    static int id(ResourceLocation model){
        for(int i=0;i<MODELS.length;i++)if(MODELS[i].equals(model))return i;
        return -1;
    }
    static int id(VetturaVehicle v){return v==null?-1:id(v.model());}
    static Vec3[] beds(int index){return BEDS[index];}
    static double floor(int index){return FLOOR[index];}
    static double[] aisle(int index){return index==KHARKOV?KH_AISLE:AISLE;}
    static int count(int index){return index==KHARKOV?KH_PULLS.length:PULLS.length;}
    static boolean left(int i){return i>=12 ? (i&1)==0 : TwinFurniture.left(i);}
    static boolean overhead(int index,int i){return index==KHARKOV?i>=12:i==8||i==11;}
    static boolean inside(int index,Vec3 p){
        double up=p.y-FLOOR[index];
        // The Kharkov driver's cab is separated from the living compartment.
        if(index==KHARKOV)return Math.abs(p.x)<=1.452 && up>=-.126 && up<=2.10 && p.z>=FRONT[index] && p.z<=5.0;
        return Math.abs(p.x)<=1.193 && up>=-.145 && up<=1.89 && p.z>=FRONT[index] && p.z<=3.685;
    }
    static String label(int index,int i) {
        if (i<6) return (i<3?"左铺储物抽屉 ":"右铺储物抽屉 ")+(1+i%3);
        if(index==KHARKOV){
            String side=left(i)?"左":"右";
            if(i>=12)return side+(i>=14?"后吊柜":"操作台吊柜");
            return side+"操作台抽屉 "+(1+i%3);
        }
        if (i==8 || i==11) return i==8?"左后吊柜":"右后吊柜";
        return (i<8?"左操作台抽屉 ":"右操作台抽屉 ")+(1+i%3);
    }
    static String bedName(int n){
        return (n%2==0?"左侧":"右侧")+(n>=2?"上铺":"卧铺");
    }
    static int pick(int model,Vec3 a,Vec3 d,int mask){
        double y=a.y-FLOOR[model];
        boolean kh=model==KHARKOV;
        if(!Double.isFinite(a.x+y+a.z+d.lengthSqr()) || Math.abs(d.lengthSqr()-1)>.05)return -1;
        if(kh){
            if(a.z<FRONT[model] || a.z>5.01 || y<.25 || y>2.54)return -1;
        }else if(a.z< -1.54 || a.z>3.674 || y<.25 || y>2.04)return -1;
        Box[] pulls=kh?KH_PULLS:PULLS;
        double best=Furniture.REACH;
        int hit=-1;
        for(int side=0;side<2;side++){
            double sign=side==0?1:-1;
            double x=sign*a.x,u=sign*d.x;
            if(u>=0 || x<-.60) continue;
            for(int i=0;i<pulls.length;i++){
                if(left(i)!=(side==0))continue;
                if(kh){
                    if(i<6 && a.z>.63 || i>=6 && a.z<1.575)continue;
                }else{
                    if(i<6 && (a.z<.22 || a.z>3.018))continue;
                    if((i==8 || i==11) && a.z<1.934)continue;
                    if(i>=6 && i%3!=2 && (a.z<-.82 || a.z>.785))continue;
                }
                double slide=(mask&(1<<i))!=0?TwinFurniture.SLIDE:0;
                double t=pulls[i].hit(x,y,a.z,u,d.y,d.z,slide,true);
                if(t<best){best=t;hit=i;}
            }
            if(kh ? a.z>.63 : (a.z<.361 || a.z>2.874))continue;
            for(int n=0;n<BEDS[model].length/2;n++){
                Box mattress=kh?(n==0?KH_LOW:KH_HIGH):(n==0?LOW:HIGH);
                double t=mattress.hit(x,y,a.z,u,d.y,d.z,0,false);
                if(t>=best) continue;
                // On the K-8 leave the two long seat cushions to Vettura. Use their headrests to sleep.
                if(model==1 && a.z+t*d.z>1.056)continue;
                best=t;hit=Furniture.REAR+side+2*n;
            }
        }
        return hit;
    }
    private static final Box LOW=new Box(-1.121,-.418,.434,.695,.551,2.737);
    private static final Box HIGH=new Box(-1.121,-.418,1.153,1.486,.551,2.737);
}
