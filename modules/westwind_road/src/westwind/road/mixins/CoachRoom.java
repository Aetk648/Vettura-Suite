package westwind.road.mixins;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import westwind.road.Camp;

/** Use Pinecamp's normal validation, UI, sleep quorum and item persistence. */
@Mixin(targets="outrider.PolarCabin",remap=false)
abstract class CoachRoom {
    @Inject(method="id(Lnet/minecraft/resources/ResourceLocation;)I",at=@At("HEAD"),cancellable=true)
    private static void westwind$home(ResourceLocation model,CallbackInfoReturnable<Integer> cir){
        int i=Camp.id(model);if(i!=-1)cir.setReturnValue(i);
    }
    @Inject(method="beds",at=@At("HEAD"),cancellable=true)
    private static void westwind$bunks(int i,CallbackInfoReturnable<Vec3[]> cir){
        var h=Camp.get(i);if(h!=null)cir.setReturnValue(h.beds());
    }
    @Inject(method="floor",at=@At("HEAD"),cancellable=true)
    private static void westwind$floor(int i,CallbackInfoReturnable<Double> cir){
        var h=Camp.get(i);if(h!=null)cir.setReturnValue(h.floor());
    }
    @Inject(method="inside",at=@At("HEAD"),cancellable=true)
    private static void westwind$test(int i,Vec3 p,CallbackInfoReturnable<Boolean> cir){
        var h=Camp.get(i);if(h!=null)cir.setReturnValue(h.contains(p));
    }
    @Inject(method="pick",at=@At("HEAD"),cancellable=true)
    private static void westwind$touch(int i,Vec3 a,Vec3 d,int mask,CallbackInfoReturnable<Integer> cir){
        var h=Camp.get(i);if(h!=null)cir.setReturnValue(h.pick(a,d,mask));
    }
}
