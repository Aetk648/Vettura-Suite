package winch;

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
    static final ResourceLocation WOLF=ResourceLocation.parse("frostline:ram03");
    static final ResourceLocation COACH=ResourceLocation.parse("frostline:bus15");
    static final ResourceLocation TAIGA=ResourceLocation.parse("polarway:taiga");
    static final ResourceLocation H1=ResourceLocation.parse("ridgeline:h1");
    static final ResourceLocation LC80=ResourceLocation.parse("ridgeline:lc80");
    static final ResourceLocation MAN=ResourceLocation.parse("suntrail:man8");
    static final ResourceLocation DUNE=ResourceLocation.parse("badlands:dune");
    static final ResourceLocation EMBER=ResourceLocation.parse("badlands:ember");
    static final ResourceLocation CARRIER=ResourceLocation.parse("zenith:carrier");
    static final ResourceLocation ATLAS=ResourceLocation.parse("zenith:atlas");
    static final ResourceLocation JY=ResourceLocation.parse("zenith:jy20");
    static final double REACH=4.8, MAX=20, STOP=1.45;
    record Mount(double forward, double up) {
        Point on(PickupTruckEntity e){return new Point(e,forward,up);}
    }
    // Front rollers and rear tow eyes are model-local. Lighter recovery
    // vehicles use a lower top line speed, with the same controlled take-up.
    record Rig(Mount front, Mount rear, double speed) {}
    // Join the two bumper shackles with a short bridle. Its centre takes the load.
    static final Mount BRIDLE=new Mount(6.12,1.16);
    private static final Map<ResourceLocation,Rig> RIGS=Map.ofEntries(
        Map.entry(ATLAS,new Rig(BRIDLE,new Mount(-5.53,.87),1.71)),
        Map.entry(JY,new Rig(new Mount(5.84,.74),new Mount(-4.94,.87),1.62)),
        Map.entry(DUNE,new Rig(new Mount(3.159,1.037),new Mount(-2.89,.822),1.64)),
        Map.entry(EMBER,new Rig(new Mount(3.159,1.037),new Mount(-2.89,.822),1.58)),
        Map.entry(MAN,new Rig(new Mount(5.112,.858),new Mount(-4.53,.902),1.95)),
        Map.entry(WOLF,new Rig(new Mount(3.222,.72),new Mount(-3.417,.438),1.95)),
        Map.entry(TAIGA,new Rig(new Mount(3.777,1.566),new Mount(-3.797,1.068),1.95)),
        Map.entry(H1,new Rig(new Mount(2.958,.681),new Mount(-2.847,.492),1.75)),
        Map.entry(LC80,new Rig(new Mount(3.035,.859),new Mount(-2.986,.52),1.50)),
        // NORTHROAD-BEGIN
        Map.entry(ResourceLocation.parse("northroad:t813"),new Rig(new Mount(4.71600,1.06100),new Mount(-4.63100,1.07700),1.86)),
        Map.entry(ResourceLocation.parse("northroad:t810"),new Rig(new Mount(3.49600,0.98700),new Mount(-3.41100,1.00300),1.77)),
        Map.entry(ResourceLocation.parse("northroad:u_expedition"),new Rig(new Mount(3.26000,1.06200),new Mount(-3.17600,0.99300),1.64)),
        Map.entry(ResourceLocation.parse("northroad:kamaz6"),new Rig(new Mount(4.25100,1.01100),new Mount(-4.16600,1.02700),1.77)),
        Map.entry(ResourceLocation.parse("northroad:hxbox"),new Rig(new Mount(4.98600,1.08900),new Mount(-4.90100,1.10500),1.86)),
        Map.entry(ResourceLocation.parse("northroad:hx6"),new Rig(new Mount(4.49100,1.08100),new Mount(-4.40600,1.09700),1.77)),
        Map.entry(ResourceLocation.parse("northroad:m250"),new Rig(new Mount(4.28600,0.99900),new Mount(-4.20100,1.01500),1.77)),
        Map.entry(ResourceLocation.parse("northroad:k4310"),new Rig(new Mount(3.98600,1.00800),new Mount(-3.90100,1.00300),1.77)),
        Map.entry(ResourceLocation.parse("northroad:k63968"),new Rig(new Mount(4.69600,1.11400),new Mount(-4.61100,1.12100),1.77)),
        Map.entry(ResourceLocation.parse("northroad:kat1"),new Rig(new Mount(4.39100,1.05900),new Mount(-4.30600,1.07500),1.77)),
        Map.entry(ResourceLocation.parse("northroad:hx8"),new Rig(new Mount(5.16600,1.11500),new Mount(-5.08100,1.13100),1.86)),
        Map.entry(ResourceLocation.parse("northroad:kamaz80"),new Rig(new Mount(4.10100,0.99300),new Mount(-4.01600,1.00900),1.77)),
        Map.entry(ResourceLocation.parse("northroad:hx_loader"),new Rig(new Mount(5.22100,1.11300),new Mount(-5.13600,1.12900),1.86)),
        Map.entry(ResourceLocation.parse("northroad:fj40"),new Rig(new Mount(2.03250,0.75184),new Mount(-1.99750,0.50784),1.31)),
        Map.entry(ResourceLocation.parse("northroad:lc60_tour"),new Rig(new Mount(2.49000,0.62796),new Mount(-2.45500,0.49696),1.49)),
        Map.entry(ResourceLocation.parse("northroad:lc62_hart"),new Rig(new Mount(2.52750,0.66604),new Mount(-2.49250,0.53504),1.49)),
        Map.entry(ResourceLocation.parse("northroad:lc62_turbo"),new Rig(new Mount(2.53500,0.64700),new Mount(-2.50000,0.51600),1.49)),
        Map.entry(ResourceLocation.parse("northroad:lc70_snow"),new Rig(new Mount(2.15500,0.65516),new Mount(-2.12000,0.52416),1.31))
        // NORTHROAD-END
    );
    // Keep the normal bumper locations for an engineering truck *being*
    // rescued. Its own working line leaves the opposite end, above the rear.
    static Rig rig(ResourceLocation id){return id==null?null:RIGS.get(id);}
    static Mount winch(ResourceLocation id){
        if(ATLAS.equals(id))return new Mount(-6.35,3.55);
        if(JY.equals(id))return new Mount(-5.9,3.05);
        var rig=rig(id);
        return rig==null?null:rig.front();
    }
    // Leave room for the vertical drop to a low bumper at the end of a pull.
    private static boolean northern(ResourceLocation id){return id!=null && "northroad".equals(id.getNamespace()) && rig(id)!=null;}
    static double stopHeightAdjusted(ResourceLocation id,double dy){
        return (TAIGA.equals(id)||H1.equals(id)||LC80.equals(id)||DUNE.equals(id)||EMBER.equals(id)||northern(id))?Math.clamp(1.60*Math.abs(dy)+.06,STOP,2.25):STOP;
    }
    static int part(PickupTruckEntity truck,String name) {
        var parts=truck.layout().openings;
        for(int i=0;i<parts.size();i++)if(name.equals(parts.get(i).bone()))return i;
        return -1;
    }
    static double drop(PickupTruckEntity truck,String name,float f){
        int i=part(truck,name);
        if(i<0)return 0;
        if(!truck.level().isClientSide())return truck.partOpen(i)?1:0;
        double travel=truck.layout().openings.get(i).angle();
        return travel==0?0:Math.clamp(truck.partAngle(i,f)/travel,0d,1d);
    }
    record Point(PickupTruckEntity truck, double forward, double up) {
        boolean crane(){return forward==-6.35 && ATLAS.equals(truck.vehicleType().id);}
        boolean grappler(){return forward==-5.9 && JY.equals(truck.vehicleType().id);}
        boolean overhead(){return crane() || grappler();}
        Vec3 pos(){return point(1,false);}
        private Vec3 point(float t,boolean display) {
            double u=up,a=forward;
            if(crane())u-=2.35*drop(truck,"hook",t);
            if(grappler()){
                double r=Math.toRadians(14)*drop(truck,"grab",t);
                a=.73-(.34*Math.sin(r)+6.63*Math.cos(r));
                u=2.71+.34*Math.cos(r)-6.63*Math.sin(r);
            }
            return display?truck.framePoint(a,0,u,t):truck.point(a,0,u);
        }
        Vec3 outward(){return truck.point(forward,0,up).subtract(truck.point(0,0,up)).normalize();}
        Vec3 frame(float t){return point(t,true);}
    }
    static Point nose(PickupTruckEntity e){
        var type=e.vehicleType();
        Mount mount=type==null?null:winch(type.id);
        return mount!=null?mount.on(e):null;
    }
    static Point end(PickupTruckEntity e,VetturaVehicle v, boolean front) {
        if(CARRIER.equals(v.model()))return (front?BRIDLE:new Mount(-4.94,.87)).on(e);
        if(COACH.equals(v.model()))return new Point(e,front?6.288:-4.103,front?.60:.53);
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
                // Include the parked hook below the Taiga drum when taking the line.
                double radius=source!=null?1.02:end.overhead()?.76:TAIGA.equals(v.model())?.84:.69;
                if(miss>radius||miss>distance*.65||!clear(p,eyes,anchor))continue;
                double score=miss+.115*t;
                if(score<best){best=score;result=end;}
            }
        }
        return result;
    }
    static boolean aligned(Point front,Point other,Vec3 vector){
        if(front.overhead()){
            // A steep line is normal near the high sheave. Check the ground
            // bearings independently, retaining the two opposing bumper cones.
            Vec3 along=vector.multiply(1,0,1).normalize();
            return front.outward().dot(along)>.57 && other.outward().dot(along)<-.52 && Math.abs(vector.y)<5.1;
        }
        Vec3 dir=vector.normalize();
        return front.outward().dot(dir)>.50 && other.outward().dot(dir)<-.50 && Math.abs(dir.y)<.56;
    }
}
