package pinecamp;

import com.antaurora.vettura.api.VetturaVehicle;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Pick the nearest usable surface, in the selected camper’s local frame. */
final class Furniture {
    // The first nine indices are persistent inventory keys from 1.1.0.
    static final int BASE = 9, REAR_CABINETS = 13, SHELF = 15;
    static final int DRAWERS = SHELF+1, REAR = DRAWERS, LOFT = REAR+1;
    static final int LEFT_BED = LOFT+1, RIGHT_BED = LEFT_BED+1;
    static final double REACH = 2.65;
    static final double SLIDE = .258;
    static final int ALL = (1<<DRAWERS)-1;
    static final Box[] FIXTURES = new Box[RIGHT_BED+1];
    static {
        int ix = 0;
        for(double[] group : new double[][]{{.305,.799,3},{.817,1.404,1},{1.422,1.90,2}}) {
            for(int r=0;r<(int)group[2];r++) {
                double y = .791+.68*r/group[2];
                FIXTURES[ix++] = new Box(-.57,-.501,y-.009,y+.68/group[2]-.015,group[0]-.007,group[1]+.007);
            }
        }
        for(int i=0;i<3;i++) {
            double x=-.454+i*.289;
            FIXTURES[ix++] = new Box(x-.005,x+.281,.746,1.152,2.606,2.674);
        }
        for(int i=0;i<4;i++){
            double z=.286+.589*i;
            FIXTURES[ix++] = new Box(-.693,-.614,2.687,3.163,z-.006,z+.567);
        }
        for(double x:new double[]{-1.076,.016})
            FIXTURES[ix++] = new Box(x-.006,x+1.053,2.841,3.154,3.36,3.425);
        // Small linen pull-out in the bookshelf immediately above the fridge.
        FIXTURES[SHELF] = new Box(-.62,-.574,2.224,2.405,2.384,2.537);
        FIXTURES[REAR]=new Box(-1.00,1.00,1.216,1.495,2.635,3.79);
        FIXTURES[LOFT]=new Box(-1.07,1.07,2.295,2.539,-1.97,.239);
        FIXTURES[LEFT_BED]=new Box(-1.12,-.44,1.07,1.24,-1.91,.15);
        FIXTURES[RIGHT_BED]=new Box(.44,1.12,1.07,1.24,-1.91,.15);
    }

    private static final Box ROADCREW_BED = new Box(-1.075,-.42,1.135,1.407,-2.15,.044);
    static boolean sideDrawer(int i) {
        return i<6 || (i>=BASE && i<REAR_CABINETS) || i==SHELF;
    }

    static int pick(Player p, VetturaVehicle vehicle, int extended) {
        if(p==null || p.isSleeping() || p.isPassenger() || !Cabin.inside(p,vehicle))return -1;
        if(Cabin.compact(vehicle))return TwinFurniture.pick(Cabin.eyes(p,vehicle),Cabin.look(p,vehicle),extended);
        Vec3 origin=Cabin.eyes(p,vehicle), look=Cabin.look(p,vehicle);
        int polar=PolarCabin.id(vehicle);
        if(polar>=0)return PolarCabin.pick(polar,origin,look,extended);
        if(Cabin.roadcrew(vehicle))return pickRoadcrew(origin,look,extended);
        return pick(origin,look,extended,Cabin.hasLoft(vehicle),Cabin.bus(vehicle));
    }

    // Roadcrew uses target 17 for the window berth in place of a loft.
    static int pickRoadcrew(Vec3 origin,Vec3 look,int extended) {
        if(origin.z>=.17)return pick(origin,look,extended,false,false);
        if (!Double.isFinite(origin.lengthSqr()+look.lengthSqr()) || Math.abs(look.lengthSqr()-1)>.05
            || origin.z < -2.28 || origin.y < .84 || origin.y > 3.17 || look.y >= 0 || look.x >= 0) return -1;
        double t=ROADCREW_BED.hit(origin.x,origin.y,origin.z,look.x,look.y,look.z,0,false);
        return t<REACH ? LOFT : -1;
    }

    static int pick(Vec3 origin, Vec3 look, int extended, boolean loft) {
        return pick(origin,look,extended,loft,false);
    }

    static int pick(Vec3 origin, Vec3 look, int extended, boolean loft, boolean bus) {
        double x=origin.x, y=origin.y, z=origin.z;
        double dx=look.x, dy=look.y, dz=look.z;
        if (!Double.isFinite(x+y+z+dx+dy+dz) || dx*dx+dy*dy+dz*dz<.95 || dx*dx+dy*dy+dz*dz>1.05) return -1;
        if (z<(bus?-2.4:.17) || z>3.79 || y<.84 || y>3.16) return -1;
        int result=-1;
        double distance=REACH;
        for(int i=0;i<FIXTURES.length;i++) {
            // Aisle access to the two longitudinal bus berths. Keep the
            // original kitchen's reach limits independent of the longer cab.
            if (i>=LEFT_BED) {
                if (!bus || dy>=0 || z>.83)continue;
            } else if (z<.17)continue;
            if (i<6 && (x<-.53 || z>2.47 || z<.20 || dx>=0))continue;
            if (i>=6 && i<9 && (z>2.665 || dz<=0 || Math.abs(x)>.54))continue;
            if (i>=BASE && i<REAR_CABINETS && (x<-.605 || dx>=0))continue;
            if (i>=REAR_CABINETS && i<SHELF && (z>3.409 || dz<=0))continue;
            if (i==SHELF && (x<-.56 || dx>=0))continue;
            if (i==LOFT && (!loft || dy<0 || dz>=0))continue;
            if (i==REAR && z<1.0)continue;
            double delta=i<DRAWERS && (extended&(1<<i))!=0?SLIDE:0;
            double t=FIXTURES[i].hit(x,y,z,dx,dy,dz,delta,sideDrawer(i));
            if(t<distance){distance=t;result=i;}
        }
        if (result<0) return -1;
        if (result < 6 && COUNTER.hit(x,y,z,dx,dy,dz,0,false)<distance) return -1;
        if (result>=BASE && result<DRAWERS && COOLER.hit(x,y,z,dx,dy,dz,0,false)<distance) return -1;
        if (((result>=6 && result<BASE) || result==REAR || (result>=REAR_CABINETS && result<SHELF))
                && (DINETTE.hit(x,y,z,dx,dy,dz,0,false)<distance ||
           FRIDGE.hit(x,y,z,dx,dy,dz,0,false)<distance)) return -1;
        return result;
    }
    static final Box COUNTER=new Box(-1.1,-.492,1.48,1.593,.257,1.94);
    // Above 2.15 the book shelf is recessed. Don't treat the air in front of the books as a solid wall.
    static final Box COOLER=new Box(-1.1,-.501,.69,2.15,1.945,2.59);
    static final Box FRIDGE=new Box(-1.1,-.501,.69,2.63,1.945,2.59);
    static final Box DINETTE=new Box(.437,1.09,.69,1.845,2.38,2.598);
    static String name(int i) {
        if(i<6)return "厨房抽屉 "+(i+1);
        if(i<BASE)return "床下抽屉 "+(i-5);
        if(i<REAR_CABINETS)return "厨房吊柜 "+(i-BASE+1);
        if(i<SHELF)return "车尾吊柜 "+(i-REAR_CABINETS+1);
        if(i==SHELF)return "冰箱上方收纳盒";
        if(i==LEFT_BED)return "左侧单人床";
        if(i==RIGHT_BED)return "右侧单人床";
        return i==REAR?"车尾床":"额头床";
    }
    record Box(double x0,double x1,double y0,double y1,double z0,double z1) {
        double hit(double x,double y,double z,double dx,double dy,double dz,double delta,boolean kitchen) {
            // Include the tray when open so the player can also click down into it.
            double low=0,high=REACH;
            for(int a=0;a<3;a++){
                double pos=a==0?x:a==1?y:z;
                double dir=a==0?dx:a==1?dy:dz;
                double start=a==0?x0:a==1?y0:z0-(kitchen?0:delta);
                double end=a==0?x1+(kitchen?delta:0):a==1?y1:z1;
                if(Math.abs(dir)<1e-9) {
                    if(pos<start || pos>end) return Double.POSITIVE_INFINITY;
                    continue;
                }
                double near=(start-pos)/dir, far=(end-pos)/dir;
                low=Math.max(low,Math.min(near,far));
                high=Math.min(high,Math.max(near,far));
                if(low>high)return Double.POSITIVE_INFINITY;
            }
            return low;
        }
    }
}
