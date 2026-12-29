package outrider;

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
    static int pick(Player p,VetturaVehicle v,int extended) {
        if(p==null || p.isSleeping() || p.isPassenger() || !Cabin.inside(p,v))return -1;
        return PolarCabin.pick(PolarCabin.id(v),Cabin.eyes(p,v),Cabin.look(p,v),extended);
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
