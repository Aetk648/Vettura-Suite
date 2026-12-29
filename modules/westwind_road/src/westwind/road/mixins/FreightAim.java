package westwind.road.mixins;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleLayout;
import com.antaurora.vettura.vehicle.VehicleLayout.Zone;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import westwind.road.Entry;

/** Two open lockers can line up exactly. Compare distances only
 * for accessible storage and only when the original ray reached a locker
 * or a hatch. A nearer closed part remains authoritative. */
@Mixin(value=PickupTruckEntity.class, remap=false)
abstract class FreightAim {
    @Inject(method="pick",at=@At("RETURN"),cancellable=true)
    private void westwind$near(Player player, CallbackInfoReturnable<VehicleLayout.Pick> result){
        var best=result.getReturnValue();
        if(best==null || (best.zone()!=Zone.STORAGE && best.zone()!=Zone.OPENING))return;
        var truck=(PickupTruckEntity)(Object)this;
        var layout=truck.layout();
        Entry entry=Entry.of(truck);
        if(layout.storage.size()<2||entry==null||(!entry.home()&&!entry.trailer()))return;
        int bits=truck.storageBits();
        if(bits==0)return;
        var eye=truck.local(truck.viewEye(player));
        var look=truck.localDir(player.getViewVector(1));
        for(int i=0;i<layout.storage.size();i++){
            if((bits&(1<<i))==0)continue;
            var bin=layout.storage.get(i);
            // A shared line of sight can cross a hatch several metres behind
            // this open bay. Keep both the 4.5-block limit and the stock hit box.
            if(bin.lid()==null)continue;
            double dist=bin.box().hit(eye,look,Math.min(4.5,best.distance()));
            if(dist>=0 && dist+.0001<best.distance())best=new VehicleLayout.Pick(Zone.STORAGE,dist,i);
        }
        if(best!=result.getReturnValue())result.setReturnValue(best);
    }
}
