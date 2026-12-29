package roadwear.mixin;

import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vettura.vehicle.VehicleDamage;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import roadwear.Roadwear;

@Mixin(value=VehicleDamage.class,remap=false)
abstract class WorkshopMixin {
    @Shadow @Final private PickupTruckEntity truck;
    @Inject(method="repair",at=@At("RETURN"))
    private void roadwear$afterService(CallbackInfo ci){Roadwear.serviced(truck);}
}
