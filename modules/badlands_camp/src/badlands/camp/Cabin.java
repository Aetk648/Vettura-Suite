package badlands.camp;

import java.util.UUID;
import com.antaurora.vettura.api.VetturaApi;
import com.antaurora.vettura.api.VetturaVehicle;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Geometry shared by the local prompt and server-side reach checks. */
public final class Cabin {
    private static final ResourceLocation DUNE = ResourceLocation.parse("badlands:dune");
    private static final ResourceLocation EMBER = ResourceLocation.parse("badlands:ember");
    private static final double RANGE = 6.5;
    private Cabin() {}

    static boolean dune(VetturaVehicle v) {return DUNE.equals(v.model());}
    static boolean supported(VetturaVehicle v) {
        return v!=null && v.valid() && v.entity() instanceof PickupTruckEntity &&
            (dune(v) || EMBER.equals(v.model()));
    }
    public static VetturaVehicle from(Entity e) {
        return e==null || e.isRemoved()?null:VetturaApi.vehicle(e).filter(Cabin::supported).orElse(null);
    }
    private static boolean near(Player p,VetturaVehicle v) {
        return supported(v) && v.entity().level()==p.level() && p.distanceToSqr(v.entity())<=RANGE*RANGE;
    }
    static VetturaVehicle find(Player p, UUID id) {
        if(!(p.level() instanceof ServerLevel level))return null;
        VetturaVehicle v=from(level.getEntity(id));
        return near(p,v) && id.equals(v.id())?v:null;
    }

    private static PickupTruckEntity truck(VetturaVehicle v){return (PickupTruckEntity)v.entity();}
    public static Vec3 world(VetturaVehicle v,Vec3 q){return truck(v).point(-q.z,q.x,q.y);}
    private static Vec3 local(double[] fru){return new Vec3(fru[1],fru[2],-fru[0]);}
    public static Vec3 feet(Player p,VetturaVehicle v){return local(truck(v).local(p.position()));}
    public static Vec3 eyes(Player p,VetturaVehicle v){return local(truck(v).local(truck(v).viewEye(p)));}

    public static boolean parked(VetturaVehicle v) {
        return supported(v) && Math.abs(v.speed())<=.15 && !truck(v).tipped() && !v.wrecked();
    }
    public static boolean allowed(Player p,VetturaVehicle v) {
        return p.isAlive() && !p.isSpectator() && !p.isPassenger() && near(p,v)
            && (!v.locked() || p.isCreative() || v.hasAccess(p.getUUID()));
    }
    public static boolean canUse(Player p,VetturaVehicle v) {
        return allowed(p,v) && parked(v);
    }

    // Raised ladder above the left rear wheel. The lower bound leaves the
    // filler, front doors and rear passenger handle to the native picker.
    public static Vec3 aim(VetturaVehicle v) {
        return new Vec3(-1.419,dune(v)?2.474:2.511,1.525);
    }
    public enum Action {
        FOLD("收起帐篷"), DEPLOY("展开帐篷"), CLOSE("拉上布帘"), OPEN("拉开布帘"), SLEEP("进入帐篷睡觉");
        final String label;
        Action(String label){this.label=label;}
    }
    public record Pick(VetturaVehicle vehicle, Action action, double distanceSq) {}
    private record Roof(double top, double front, double rear, AABB ladder, AABB latch, AABB pull, AABB canvas) {
        Roof(double top,double front,double rear) {
            this(top,front,rear,
                new AABB(-1.481,1.965,1.216,-1.35,top+.252,1.834),
                new AABB(-1.325,top+.077,.05,-1.28,top+.18,.31),
                new AABB(-1.40,top-.052,-.14,-1.17,top+.32,.50),
                new AABB(-1.06,0,front,1.06,top+1.38,rear));
        }
    }
    private static final Roof SAND = new Roof(2.79,-1.215,1.012);
    private static final Roof FIRE = new Roof(2.86,-.494,2.423);
    private static Roof roof(VetturaVehicle v){return dune(v)?SAND:FIRE;}

    private static Pick hit(Player p,VetturaVehicle v){
        Roof r=roof(v);
        Vec3 eye=eyes(p,v), ray=local(truck(v).localDir(p.getLookAngle()));
        Vec3 end=eye.add(ray.scale(Math.min(4.5,p.blockInteractionRange())));
        Tent t=Tent.of(v.entity());
        // Clip the near wall first. A ray through the car must never reach the far pull.
        Vec3 cloth=t.folded()?null:r.canvas.clip(eye,end).orElse(null);
        if(cloth!=null && cloth.y<r.top+.34)cloth=null;
        Vec3 pull=null,ladder=null;
        if(eye.x < -1.34 && ray.x>.05){
            pull=r.pull.clip(eye,end).orElse(null);
            ladder=r.ladder.clip(eye,end).orElse(null);
            if(pull!=null && r.latch.clip(eye,end).isPresent())cloth=null;
        }
        // At steep angles a curtain tab projects over the edge of a rail or ladder.
        // Prefer the canvas when aiming above those handles at the fabric plane.
        Vec3 impact;
        Action action;
        if(cloth!=null && ((pull==null && ladder==null) || cloth.y>=r.top+.68)){
            impact=cloth;
            action=t.closed()?Action.OPEN:Action.CLOSE;
        } else if(pull!=null || ladder!=null) {
            impact=pull!=null?pull:ladder;
            action=t.folded()?Action.DEPLOY:pull!=null?Action.FOLD:Action.SLEEP;
        } else return null;
        Vec3 a=world(v,eye),b=world(v,impact);
        var block=p.level().clip(new ClipContext(a,b,ClipContext.Block.OUTLINE,ClipContext.Fluid.NONE,p));
        return block.getType()==HitResult.Type.MISS?new Pick(v,action,a.distanceToSqr(b)):null;
    }
    /** The same empty-hand hit test drives the native badge and the server action. */
    public static Pick pick(Player p) {
        if(p==null || !p.isAlive() || p.isSpectator() || p.isPassenger() || p.isSleeping()
            || !p.getMainHandItem().isEmpty())return null;
        Pick result=null;
        for(var truck:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(RANGE))){
            VetturaVehicle v=from(truck);
            if(!near(p,v))continue;
            Pick hit=hit(p,v);
            if(hit!=null && (result==null || hit.distanceSq<result.distanceSq))result=hit;
        }
        return result;
    }
    static VetturaVehicle nearby(Player p){
        VetturaVehicle result=null;
        double min=Double.POSITIVE_INFINITY;
        for(var truck:p.level().getEntitiesOfClass(PickupTruckEntity.class,p.getBoundingBox().inflate(RANGE))){
            VetturaVehicle v=from(truck);
            if(!near(p,v))continue;
            double d=truck.distanceToSqr(p);
            if(d<min){min=d;result=v;}
        }
        return result;
    }
    /** Conservative volume of the rising canopy in world coordinates, including roof gear. */
    static AABB sweep(VetturaVehicle v) {
        Roof r=roof(v);
        double width=dune(v)?1.14:1.41;
        Vec3 center=world(v,new Vec3(0,r.top+1.065,(r.front+r.rear)/2));
        AABB bounds=new AABB(center,center);
        for(double x:new double[]{-width,width})for(double y:new double[]{r.top+.16,r.top+1.97})
            for(double z:new double[]{r.front-.08,r.rear+.08}){
                Vec3 q=world(v,new Vec3(x,y,z));
                bounds=bounds.minmax(new AABB(q,q));
            }
        return bounds;
    }
}
