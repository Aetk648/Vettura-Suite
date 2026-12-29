package roadwear.mixin;

import com.antaurora.vettura.client.vehicle.PickupTruckRenderer;
import com.antaurora.vettura.vehicle.PickupTruckEntity;
import com.antaurora.vextris.mesh.MeshBone;
import com.antaurora.vextris.mesh.MeshModel;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import roadwear.client.BodyOverlay;
import roadwear.client.WheelMarks;
import com.antaurora.vextris.client.MeshGpuCache;
import net.minecraft.resources.ResourceLocation;
import org.spongepowered.asm.mixin.injection.ModifyArg;

@Mixin(value=PickupTruckRenderer.class,remap=false)
abstract class BodyRendererMixin {
    @Inject(method="whole",at=@At("HEAD"))
    private void roadwear$begin(PickupTruckEntity t,float yaw,float f,PoseStack pose,MultiBufferSource out,int light,CallbackInfo ci){
        BodyOverlay.start(t,f);
    }
    @Inject(method="bent",at=@At("RETURN"))
    private static void roadwear$mesh(CallbackInfoReturnable<MeshModel> cir){BodyOverlay.model(cir.getReturnValue());}

    @Inject(method="hinge(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/antaurora/vextris/mesh/MeshBone;Lcom/antaurora/vettura/client/vehicle/PickupTruckRenderer$State;)V",at=@At("RETURN"))
    private static void roadwear$bone(PoseStack stack,MeshBone bone,@Coerce Object state,CallbackInfo ci){
        BodyOverlay.pose(stack,bone);
    }
    @Inject(method="drawWheels",at=@At("HEAD"))
    private static void roadwear$wheels(CallbackInfo ci){BodyOverlay.wheels();}

    @ModifyArg(method="drawWheels",at=@At(value="INVOKE",target="Lcom/antaurora/vettura/vehicle/PickupTruckEntity;wheelSpin(IF)F"),index=0)
    private static int roadwear$index(int i){WheelMarks.select(i);return i;}

    @Inject(method="drawWheels",at=@At(value="INVOKE",target="Lcom/antaurora/vettura/client/vehicle/PickupTruckRenderer$Look;spare()[F",ordinal=0))
    private static void roadwear$spare(CallbackInfo ci){WheelMarks.end();}

    @Inject(method="drawWheels",at=@At("RETURN"))
    private static void roadwear$end(CallbackInfo ci){WheelMarks.end();}

    @Inject(method="cachedOrCpu",at=@At("HEAD"))
    private static void roadwear$tyre(MeshModel mesh,MeshBone bone,MeshGpuCache.PartSelector selector,
            ResourceLocation texture,PoseStack pose,MultiBufferSource buffers,int light,float[] tint,CallbackInfo ci){
        WheelMarks.capture(mesh,bone,selector,pose);
    }

    @Inject(method="whole",at=@At(value="INVOKE",target="Lcom/antaurora/vextris/client/GpuGeometry$Batch;close()V",ordinal=0,shift=At.Shift.AFTER))
    private void roadwear$emit(PickupTruckEntity t,float yaw,float f,PoseStack pose,MultiBufferSource out,int light,CallbackInfo ci){
        BodyOverlay.flush(t,out,light);
    }
    @Inject(method="whole",at=@At("RETURN"))
    private void roadwear$finish(PickupTruckEntity t,float yaw,float f,PoseStack pose,MultiBufferSource out,int light,CallbackInfo ci){
        BodyOverlay.flush(t,out,light);
    }
}
