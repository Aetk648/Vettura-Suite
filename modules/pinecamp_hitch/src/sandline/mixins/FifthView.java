package sandline.mixins;
import com.antaurora.vettura.client.vehicle.PickupTruckRenderer;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import sandline.Towbar;

/** Apply a world-axis offset inside the vehicle's balanced transform.
 * Both the stock mesh and workshop parts use this stack. */
@Mixin(value=PickupTruckRenderer.class,remap=false)
abstract class FifthView {
    @Inject(method="whole",at=@At(value="INVOKE",
      target="Lcom/mojang/blaze3d/vertex/PoseStack;pushPose()V",ordinal=0,shift=At.Shift.AFTER))
    private void postline$drawPin(PickupTruckEntity t,float yaw,float partial,PoseStack pose,MultiBufferSource source,int light,CallbackInfo ci){
        if(PickupTruckRenderer.preview)return;
        var delta=Towbar.jointShift(t,partial);
        if(delta.lengthSqr()>1.e-10)pose.translate(delta.x,delta.y,delta.z);
    }
}
