package westwind.road.mixins;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.AABB;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.ClipContext;
import net.minecraft.core.BlockPos;
import net.neoforged.neoforge.entity.PartEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import westwind.road.Entry;

@Mixin(targets="sandline.Hitch",remap=false)
abstract class FifthWheel {
    @Shadow private static void separate(PickupTruckEntity a,PickupTruckEntity b,String why){throw new AssertionError();}
    @Shadow static Vec3 forward(PickupTruckEntity t){throw new AssertionError();}
    @Shadow static PickupTruckEntity pick(net.minecraft.world.entity.player.Player p){throw new AssertionError();}
    @Shadow public static Vec3 end(PickupTruckEntity t){throw new AssertionError();}

    // Unlisted base-game vehicles keep the universal bumper adapter. A Westwind
    // model without a fitted hitch should never offer a misleading I prompt.
    @Inject(method="pin",at=@At("HEAD"),cancellable=true)
    private static void westwind$installed(PickupTruckEntity t,CallbackInfoReturnable<Double> cir){
        var e=Entry.of(t);
        if(e!=null && e.pin()==0)cir.setReturnValue(0d);
    }

    @Inject(method="end",at=@At("HEAD"),cancellable=true)
    private static void westwind$pin(PickupTruckEntity t,CallbackInfoReturnable<Vec3> cir){
        var e=Entry.of(t);
        if(e!=null && (e.tractor()||e.semi()))cir.setReturnValue(t.point(e.pin(),0,1.228));
    }
    @Inject(method="create",at=@At("HEAD"),cancellable=true)
    private static void westwind$clear(ServerPlayer player,PickupTruckEntity t,CallbackInfo ci){
        var e=Entry.of(t);if(e==null)return;
        if(!e.hitch()){
            ci.cancel();player.displayClientMessage(Component.literal("这辆车未安装拖钩"),true);return;
        }
        if(!e.tractor())return;
        // A semitrailer nose extends ahead of its pin, over the truck frame.
        Vec3 f=forward(t),p=end(t);
        var level=player.serverLevel();
        for(double z=-.34;z<=.86;z+=.29){
            Vec3 c=p.add(f.scale(z));
            double x=Math.abs(f.z)*1.33+Math.abs(f.x)*.17,d=Math.abs(f.x)*1.33+Math.abs(f.z)*.17;
            var area=new AABB(c.x-x,p.y-.06,c.z-d,c.x+x,p.y+2.87,c.z+d);
            if(!level.getWorldBorder().isWithinBounds(area)||
               !level.hasChunksAt(BlockPos.containing(area.minX,area.minY,area.minZ),BlockPos.containing(area.maxX,area.maxY,area.maxZ))||
               level.getBlockCollisions(null,area).iterator().hasNext()||
               !level.getEntities(t,area,v->v.isAlive()&&!v.isSpectator()&&!(v instanceof net.minecraft.world.entity.item.ItemEntity)
                    &&!(v instanceof PartEntity<?> part&&part.getParent()==t)).isEmpty()){
                ci.cancel();player.displayClientMessage(Component.literal("请清空鞍座上方，并站在车架侧面"),true);return;
            }
        }
    }
    @Inject(method="pull",at=@At("HEAD"),cancellable=true)
    private static void westwind$follow(PickupTruckEntity tractor,PickupTruckEntity pod,CallbackInfo ci){
        var match=Entry.of(pod);
        if(match==null||!match.semi())return;
        ci.cancel();
        var a=tractor.devPhysics();var b=pod.devPhysics();
        if(a==null||b==null||tractor.isRemoved())return;
        Vec3 ta=end(tractor),tb=end(pod),err=ta.subtract(tb);
        Vec3 f=forward(tractor),u=forward(pod),normal=new Vec3(u.z,0,-u.x);
        double miss=err.horizontalDistance(),align=f.dot(u);
        if(!Double.isFinite(miss+align)||miss>3.92||Math.abs(err.y)>1.69||align<.55||tractor.tipped()||pod.tipped()){
            separate(tractor,pod,"半挂受阻或转角过大，已自动摘挂");return;
        }
        double vx=a.v.x+a.w.y*(ta.z-a.com.z)-a.w.z*(ta.y-a.com.y);
        double vz=a.v.z+a.w.x*(ta.y-a.com.y)-a.w.y*(ta.x-a.com.x);
        // A fifth wheel supports the front of the trailer. Adjust pitch rate about
        // its bogie to follow the vertical speed of the saddle, including on slopes.
        // This keeps the two axles free to move on their own suspension.
        double reach=(tb.x-b.com.x)*u.x+(tb.z-b.com.z)*u.z;
        double vy=a.v.y+a.w.z*(ta.x-a.com.x)-a.w.x*(ta.z-a.com.z);
        double nose=b.v.y+b.w.z*(tb.x-b.com.x)-b.w.x*(tb.z-b.com.z);
        double pitch=Math.clamp((nose-vy-10*err.y)/Math.max(1.7,reach),-.66,.66);
        if(miss<.036&&Math.abs(err.y)<.018&&Math.hypot(vx,vz)<.02&&Math.hypot(b.v.x,b.v.z)<.04&&Math.abs(pitch)<.016)return;
        b.w.x+=pitch*normal.x*.88;
        b.w.z+=pitch*normal.z*.88;
        // Resolve tangential speed about the middle of the rear bogie, with a bounded
        // correction for joint error. Suspension, grip, terrain and collision remain native.
        double gain=Math.min(10,2.1/Math.max(.001,miss));
        double x=vx+err.x*gain,z=vz+err.z*gain;
        double longitudinal=u.x*x+u.z*z;
        double yaw=Math.clamp((normal.x*x+normal.z*z)/match.arm(),-1.19,1.19);
        double lever=(tb.x-b.com.x)*u.x+(tb.z-b.com.z)*u.z;
        double dx=x-yaw*lever*normal.x-b.v.x,dz=z-yaw*lever*normal.z-b.v.z;
        double step=Math.min(1,1.30/Math.max(.001,Math.hypot(dx,dz)));
        b.wake();b.v.x+=dx*step;b.v.z+=dz*step;b.w.y=yaw;
        var spec=pod.spec();
        for(int i=0;i<b.spinRate.length;i++){
            double r=i<spec.wheelRadius.length?spec.wheelRadius[i]:spec.radius;
            b.spinRate[i]=longitudinal/(r>.01?r:spec.radius);
        }
        double tension=err.dot(f);
        if(a.v.lengthSquared()>.18&&tension>.034&&a.v.x*f.x+a.v.z*f.z>0){
            double effort=Math.min(3530,(tension-.034)*6720);
            a.shove(ta.x,ta.y,ta.z,-effort*f.x,0,-effort*f.z);
        }
    }
}
