package iceworks;

import com.antaurora.vettura.api.VetturaVehicle;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

/** Pick the nearest usable surface, in the selected camper’s local frame. */
final class Furniture {
    static final int DRAWERS=12, RIGHT_BED=15, ALL=(1<<DRAWERS)-1;
    static final double REACH=2.72, SLIDE=.292;
    private static final Box[] RANGE={
        new Box(-0.48,-0.404,1.531,1.701,0.812,1.437),
        new Box(-0.48,-0.404,1.715,1.885,0.812,1.437),
        new Box(-0.48,-0.404,1.531,1.701,1.455,2.08),
        new Box(-0.48,-0.404,1.715,1.885,1.455,2.08),
        new Box(-0.48,-0.404,1.531,1.701,2.098,2.723),
        new Box(-0.48,-0.404,1.715,1.885,2.098,2.723),
        new Box(0.404,0.48,1.531,1.701,0.812,1.437),
        new Box(0.404,0.48,1.715,1.885,0.812,1.437),
        new Box(0.404,0.48,1.531,1.701,1.455,2.08),
        new Box(0.404,0.48,1.715,1.885,1.455,2.08),
        new Box(0.404,0.48,1.531,1.701,2.098,2.723),
        new Box(0.404,0.48,1.715,1.885,2.098,2.723),
        new Box(-1.11,-0.435,1.9,2.034,0.77,2.78),
        new Box(-1.1,-0.01,2.71,2.93,-1.49,0.69),
        new Box(0.435,1.11,1.9,2.034,0.77,2.78),
        new Box(0.01,1.1,2.71,2.93,-1.49,0.69)
    };
    static String name(int i){
        if(i>=DRAWERS)return (i<14?"左侧":"右侧")+((i&1)==0?"下铺":"额头床");
        return (i<6?"左铺":"右铺")+"抽屉 "+(1+i%6);
    }
    static int pick(Player p,VetturaVehicle v,int mask){
        if(p==null||p.isSleeping()||p.isPassenger()||!Cabin.inside(p,v))return -1;
        Vec3 a=Cabin.eyes(p,v),d=Cabin.look(p,v);
        if(!Double.isFinite(a.lengthSqr()+d.lengthSqr())||Math.abs(d.lengthSqr()-1)>.05)return -1;
        int target=-1;
        double best=REACH;
        for(int i=0;i<RANGE.length;i++){
            double slide=i<DRAWERS&&(mask&(1<<i))!=0?(i<6?SLIDE:-SLIDE):0;
            double t=RANGE[i].hit(a.x,a.y,a.z,d.x,d.y,d.z,slide);
            if(t<best){best=t;target=i;}
        }
        return target;
    }
    record Box(double x0,double x1,double y0,double y1,double z0,double z1) {
        double hit(double x,double y,double z,double dx,double dy,double dz,double delta) {
            // Include the tray when open so the player can also click down into it.
            double low=0,high=REACH;
            for(int a=0;a<3;a++){
                double pos=a==0?x:a==1?y:z;
                double dir=a==0?dx:a==1?dy:dz;
                double start=a==0?x0+Math.min(0,delta):a==1?y0:z0;
                double end=a==0?x1+Math.max(0,delta):a==1?y1:z1;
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
