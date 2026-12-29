package sandline.mixins;

import com.antaurora.vettura.client.camera.CameraPose;
import com.antaurora.vettura.client.camera.VehicleChaseCamera;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import net.minecraft.client.Camera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import sandline.Towbar;

/** The regular chase camera sizes itself only from the unit the player
 * occupies. Account for the linked van before the stock camera performs
 * its clearance and easing checks. No edits to any saved preferences. */
@Mixin(value=VehicleChaseCamera.class,remap=false)
abstract class TowChase {
    @Shadow private static PickupTruckEntity riding;
    @Shadow private static double extraBack;
    @Shadow private static double extraUp;
    @Unique private static double postline$back,postline$up;
    @Unique private static boolean postline$active;
    @Inject(method="pose",at=@At(value="INVOKE",target="Lcom/antaurora/vettura/client/camera/VehicleChaseCamera;distance()D"))
    private static void postline$span(Camera c,CameraPose base,float partial,CallbackInfoReturnable<CameraPose> cir){
        double tail=Towbar.train(riding);
        if(tail<=0)return;
        postline$active=true;
        postline$back=extraBack;postline$up=extraUp;
        extraBack=Math.max(extraBack,tail*1.54+.55);
        extraUp=Math.max(.35,extraUp-1.71);
    }
    @Inject(method="restPitch",at=@At("RETURN"),cancellable=true)
    private static void postline$lens(CallbackInfoReturnable<Float> cir){
        if(postline$active){
            float a=cir.getReturnValue();
            if(a<25)cir.setReturnValue(Math.min(25f,a+10f));
        }
    }
    @Inject(method="pose",at=@At("RETURN"))
    private static void postline$restore(Camera c,CameraPose base,float partial,CallbackInfoReturnable<CameraPose> cir){
        if(postline$active){
            extraBack=postline$back;extraUp=postline$up;
            postline$active=false;
        }
    }
}
