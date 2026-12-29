package sandline.mixins;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.physics.LevelVehicleWorld;
import com.antaurora.vettura.vehicle.physics.VehicleInput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sandline.Hitch;
import sandline.TowStep;

@Mixin(value=PickupTruckEntity.class,remap=false)
abstract class DriveFrame implements TowStep {
    @Shadow private LevelVehicleWorld world;
    @Shadow private double lastVx,lastVz;
    @Shadow private boolean lastVKnown;

    // The hitch is an external drive force. Vettura estimates impacts by
    // comparing velocity before and after the next physical step. Include
    // only the deliberate drawbar impulse in that baseline. Actual impulses
    // from terrain, blocks, traffic and tyres remain in the measured delta.
    @Override public void postline$drawbar(double dx,double dz){
        if(lastVKnown){lastVx+=dx;lastVz+=dz;}
    }
    @Shadow private void place(){throw new AssertionError();}

    // Observe only the accepted pose after Vettura has placed the vehicle.
    @Inject(method="acceptDrive",at=@At(value="INVOKE",target="Lcom/antaurora/vettura/vehicle/PickupTruckEntity;place()V",shift=At.Shift.AFTER))
    private void postline$sample(CallbackInfo ci){
        Hitch.drivePose((PickupTruckEntity)(Object)this);
    }
    @Override public void postline$advance(){
        var trailer=(PickupTruckEntity)(Object)this;
        if(world==null||trailer.level().isClientSide()||trailer.isRemoved()||trailer.devPhysics()==null)return;
        trailer.devPhysics().tick(VehicleInput.PARKED,world);
        place();
    }
}
