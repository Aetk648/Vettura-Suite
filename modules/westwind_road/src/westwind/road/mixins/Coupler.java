package westwind.road.mixins;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import westwind.road.Entry;

@Mixin(targets="sandline.Couplings",remap=false)
abstract class Coupler {
    @Inject(method="caravan",at=@At("HEAD"),cancellable=true)
    private static void westwind$egg(PickupTruckEntity t,CallbackInfoReturnable<Boolean> cir){
        if(t.vehicleType()!=null && Entry.EGG.equals(t.vehicleType().id))cir.setReturnValue(true);
    }
    @Inject(method="compatible",at=@At("HEAD"),cancellable=true)
    private static void westwind$pair(PickupTruckEntity t,PickupTruckEntity p,CallbackInfoReturnable<Boolean> cir){
        Entry a=Entry.of(t),b=Entry.of(p);
        if(a!=null&&!a.hitch() || b!=null&&!b.trailer()){cir.setReturnValue(false);return;}
        if((a!=null&&a.tractor())||(b!=null&&b.semi())){
            cir.setReturnValue(a!=null&&b!=null&&a.tractor()&&b.semi());return;
        }
        if(b!=null&&a==null){
            var id=t.vehicleType().id;
            // Retain Pinecamp's vetted compatibility policy for other trailers.
            // The existing rescue pickups also have a standard ball.
            if(id.getNamespace().equals("ridgeline")||id.toString().equals("frostline:ram03")
                    ||id.toString().equals("vettura:pickup_t15"))cir.setReturnValue(true);
        }
    }
    @Inject(method="quickModel",at=@At("HEAD"),cancellable=true)
    private static void westwind$create(Player p,PickupTruckEntity t,CallbackInfoReturnable<ResourceLocation> cir){
        Entry e=Entry.of(t);if(e==null||!e.hitch())return;
        cir.setReturnValue(e.tractor()? Entry.BOX : t.local(p.position())[1]>.02 ? Entry.EGG : Entry.FLAT);
    }
    @Inject(method="title",at=@At("HEAD"),cancellable=true)
    private static void westwind$name(ResourceLocation id,CallbackInfoReturnable<String> cir){
        if(Entry.BOX.equals(id))cir.setReturnValue("西风集装箱半挂");
        if(Entry.EGG.equals(id))cir.setReturnValue("小蛋壳露营拖车");
        if(Entry.FLAT.equals(id))cir.setReturnValue("西风敞斗拖车");
    }
}
