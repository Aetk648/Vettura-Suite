package iceworks.winch;

import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.api.VetturaVehicle;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import java.util.Map;

/** Local coordinates in the Vettura reference frame are forward, right, up. */
final class Hooks {
    private Hooks() {}
    static final ResourceLocation CAT=ResourceLocation.parse("icefield:panther"), AT=ResourceLocation.parse("icefield:at44");
    static final double REACH=4.8, MAX=20, STOP=1.45;
    record Mount(double forward, double up) {
        Point on(PickupTruckEntity e){return new Point(e,forward,up);}
    }
    // Front rollers and rear tow eyes are model-local. Lighter recovery
    // vehicles use a lower top line speed, with the same controlled take-up.
    record Rig(Mount front, Mount rear, double speed) {}
    private static final Map<ResourceLocation,Rig> RIGS=Map.of(
        CAT,new Rig(new Mount(4.39,1.205),new Mount(-3.83,.902),1.58),
        AT,new Rig(new Mount(4.258,.915),new Mount(-5.23,.297),1.82)
    );
    static Rig rig(ResourceLocation id){return id==null?null:RIGS.get(id);}
    static Mount winch(ResourceLocation id){
        var rig=rig(id);
        return rig==null?null:rig.front();
    }
    // Leave room for the vertical drop to a low bumper at the end of a pull.
    static double stopHeightAdjusted(ResourceLocation id,double dy){
        return Math.clamp(1.60*Math.abs(dy)+.06,STOP,2.25);
    }
    record Point(PickupTruckEntity truck, double forward, double up) {
        Vec3 pos(){return truck.point(forward,0,up);}
        Vec3 outward(){return pos().subtract(truck.point(0,0,up)).normalize();}
        Vec3 frame(float t){return truck.framePoint(forward,0,up,t);}
    }
    static Point nose(PickupTruckEntity e){
        var type=e.vehicleType();
        Mount mount=type==null?null:winch(type.id);
        return mount!=null?mount.on(e):null;
    }
    static Point end(PickupTruckEntity e,VetturaVehicle v, boolean front) {
        Rig rig=rig(v.model());
        if(rig!=null)return (front?rig.front():rig.rear()).on(e);
        double f=0;
        for(var b:e.layout().body) f=front?Math.max(f,b.f1()):Math.min(f,b.f0());
        return new Point(e,f+(front?.085:-.085),.74);
    }
    static boolean clear(Player p,Vec3 from,Vec3 to){
        return p.level().clip(new ClipContext(from,to,ClipContext.Block.COLLIDER,
            ClipContext.Fluid.NONE,p)).getType()==HitResult.Type.MISS;
    }
    // Both sides run the same pick. The client never chooses an entity ID or a force.
    static Point pick(Player p,PickupTruckEntity source){
        Vec3 eyes=p.getEyePosition(),dir=p.getLookAngle();
        Point result=null;
        double best=Double.POSITIVE_INFINITY;
        for(var e:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(13))){
            if(e==source||e.isRemoved())continue;
            var v=VetturaApi.vehicle(e).orElse(null);
            if(v==null||!v.valid())continue;
            Mount mount=winch(v.model());
            if(source==null&&mount==null)continue;
            for(int k=0;k<(source==null?1:2);k++){
                Point end=source==null?mount.on(e):end(e,v,k==0);
                Vec3 anchor=end.pos();
                Vec3 ray=anchor.subtract(eyes);
                double distance=ray.length(),t=ray.dot(dir);
                if(t<=0||distance>REACH||ray.dot(end.outward())>.37)continue;
                Vec3 off=ray.subtract(dir.scale(t));
                double miss=off.length();
                // Include the parked hook below the Panther drum when taking the line.
                double radius=source!=null?1.02:CAT.equals(v.model())?.84:.69;
                if(miss>radius||miss>distance*.65||!clear(p,eyes,anchor))continue;
                double score=miss+.115*t;
                if(score<best){best=score;result=end;}
            }
        }
        return result;
    }
    static boolean aligned(Point front,Point other,Vec3 vector){
        Vec3 dir=vector.normalize();
        return front.outward().dot(dir)>.50 && other.outward().dot(dir)<-.50 && Math.abs(dir.y)<.56;
    }
}
