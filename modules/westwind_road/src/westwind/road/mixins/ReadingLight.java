package westwind.road.mixins;
import com.antaurora.vettura.client.vehicle.PickupTruckRenderer;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import westwind.road.RoomLight;

@Mixin(value=PickupTruckRenderer.class,remap=false)
abstract class ReadingLight {
    @ModifyVariable(method="whole",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private int westwind$floor(int value,PickupTruckEntity truck,float yaw,float pt,PoseStack pose,MultiBufferSource buffers,int packed) {
        return RoomLight.fill(value,RoomLight.level(truck));
    }
    // In Vettura 1.2.9 only the automatic dome lamps use this first input to glow().
    // The door pose and the actual open/closed state are untouched.
    @ModifyVariable(method="glow",at=@At("HEAD"),argsOnly=true,ordinal=0)
    private static float westwind$reading(float value,PickupTruckEntity truck,float left,float right,float pt) {
        return RoomLight.level(truck)>4?Math.max(5f,value):value;
    }
}
